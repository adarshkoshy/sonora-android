//! Adapter from Sonora's download contract to Mornye's maintained native extension manager.
//!
//! This module is Android-only. Mornye owns extension installation, QuickJS isolation,
//! permissions, settings, worker lifecycle, progress and cancellation. Sonora retains
//! provider ranking, staging validation and final file publication.

use std::sync::Arc;

use serde_json::{Value, json};
use tokio::task;

use crate::mornye_download::{
    DownloadProviderCandidate, DownloadQualityOption, MornyeDownloadRuntime,
    ProviderDownloadRequest, ProviderDownloadResult,
};

/// Native Mornye manager used by Sonora's download pipeline.
pub struct MornyeExtensionRuntime {
    manager: Arc<mornye_mobile::ExtensionManager>,
    resolution_timeout_ms: u64,
}

impl MornyeExtensionRuntime {
    /// Opens the persistent extension directories and loads installed extensions.
    ///
    /// The master key must be supplied by the Android Keystore-backed host. It is never
    /// persisted or logged by this adapter.
    pub fn new(
        source_directory: String,
        data_directory: String,
        master_key: String,
        app_version: String,
        resolution_timeout_ms: u64,
    ) -> Result<Self, String> {
        let manager = Arc::new(
            mornye_mobile::ExtensionManager::new(
                source_directory,
                data_directory,
                master_key,
                app_version,
                resolution_timeout_ms,
            )
            .map_err(|error| error.to_string())?,
        );
        // Mornye returns a report containing per-extension errors. A broken package
        // must not prevent healthy installed providers from being discovered.
        let _load_report = manager.load_all().map_err(|error| error.to_string())?;
        Ok(Self {
            manager,
            resolution_timeout_ms: if resolution_timeout_ms == 0 {
                30_000
            } else {
                resolution_timeout_ms.clamp(1_000, 300_000)
            },
        })
    }

    /// Installs a Mornye package through Mornye's own archive validation and extraction.
    pub fn install_package(&self, package_path: String) -> Result<String, String> {
        self.manager
            .install(package_path)
            .map_err(|error| error.to_string())
    }

    /// Enables or disables an installed extension using Mornye's lifecycle manager.
    pub fn set_enabled(&self, extension_id: String, enabled: bool) -> Result<(), String> {
        self.manager
            .set_enabled(extension_id, enabled)
            .map_err(|error| error.to_string())
    }

    /// Returns enabled download providers and their exact manifest-advertised quality options.
    /// Priority order is supplied by Sonora's persisted provider preferences.
    pub fn download_providers(
        &self,
        priority_order: &[String],
    ) -> Result<Vec<DownloadProviderCandidate>, String> {
        let installed = self.installed_extensions()?;
        let mut candidates = Vec::new();

        for extension in installed {
            if extension.get("has_download_provider") != Some(&Value::Bool(true))
                || extension.get("enabled") != Some(&Value::Bool(true))
                || extension.get("status").and_then(Value::as_str) != Some("loaded")
            {
                continue;
            }

            let provider_id = extension
                .get("id")
                .or_else(|| extension.get("name"))
                .and_then(Value::as_str)
                .ok_or_else(|| "Mornye returned a provider without an ID".to_owned())?
                .to_owned();
            let provider_name = extension
                .get("display_name")
                .or_else(|| extension.get("name"))
                .and_then(Value::as_str)
                .unwrap_or(&provider_id)
                .to_owned();
            let options = extension
                .get("quality_options")
                .cloned()
                .unwrap_or_else(|| Value::Array(Vec::new()));
            let quality_options: Vec<DownloadQualityOption> = serde_json::from_value(options)
                .map_err(|error| {
                    format!("invalid quality options from provider {provider_id}: {error}")
                })?;

            let priority = priority_order
                .iter()
                .position(|id| id == &provider_id)
                .map(|index| index as u32)
                .unwrap_or(u32::MAX / 2);

            candidates.push(DownloadProviderCandidate {
                provider_id,
                provider_name,
                priority,
                quality_options,
            });
        }

        candidates.sort_by_key(|provider| provider.priority);
        Ok(candidates)
    }

    fn installed_extensions(&self) -> Result<Vec<Value>, String> {
        let raw = self
            .manager
            .installed()
            .map_err(|error| error.to_string())?;
        serde_json::from_str(&raw)
            .map_err(|error| format!("Mornye returned invalid installed-extension data: {error}"))
    }

    /// Lists every installed Mornye extension, including metadata, lyrics and download providers.
    pub fn installed_extensions_json(&self) -> Result<String, String> {
        self.manager.installed().map_err(|error| error.to_string())
    }

    /// Runs Mornye's native multi-provider metadata search.
    pub fn search_metadata_providers_json(
        &self,
        query: String,
        limit: i64,
        include_extensions: bool,
        item_id: String,
        timeout_ms: u64,
    ) -> Result<String, String> {
        self.manager
            .search_metadata_providers(query, limit, include_extensions, item_id, timeout_ms)
            .map_err(|error| error.to_string())
    }

    /// Returns the currently enabled Mornye lyrics providers in priority order.
    pub fn enabled_lyrics_providers_json(&self) -> Result<String, String> {
        self.manager
            .get_enabled_lyrics_providers_json()
            .map_err(|error| error.to_string())
    }

    /// Fetches lyrics from one installed Mornye lyrics extension.
    ///
    /// The native lyrics service requires the selected provider to be enabled.
    /// Temporarily append the selected extension to the current order, fetch its
    /// own result, then restore the previous order before returning.
    pub fn lyrics_from_extension_json(
        &self,
        extension_id: String,
        spotify_id: String,
        track: String,
        artist: String,
        duration_ms: i64,
    ) -> Result<String, String> {
        let provider = format!("extension:{}", extension_id.trim().to_lowercase());
        let previous = self
            .manager
            .get_enabled_lyrics_providers_json()
            .map_err(|error| error.to_string())?;
        let mut providers: Vec<String> = serde_json::from_str(&previous)
            .map_err(|error| format!("invalid enabled Mornye lyrics providers: {error}"))?;
        if !providers.contains(&provider) {
            providers.push(provider.clone());
            self.manager
                .set_lyrics_providers_json(
                    serde_json::to_string(&providers).map_err(|error| error.to_string())?,
                )
                .map_err(|error| error.to_string())?;
        }

        let request = mornye_mobile::LyricsRequest {
            spotify_id,
            track,
            artist,
            file_path: String::new(),
            duration_ms,
        };
        let result = self
            .manager
            .get_lyrics_from_provider(provider, request, None)
            .map_err(|error| error.to_string());
        let restore = self
            .manager
            .set_lyrics_providers_json(previous)
            .map_err(|error| error.to_string());
        match (result, restore) {
            (Ok(value), Ok(())) => Ok(value),
            (Err(error), _) => Err(error),
            (Ok(_), Err(error)) => Err(format!(
                "lyrics fetched but provider order could not be restored: {error}"
            )),
        }
    }

    /// Invokes one typed Mornye metadata, lyrics, search or URL-handler operation.
    pub fn provider_call_json(
        &self,
        extension_id: String,
        method: String,
        arguments_json: String,
        timeout_ms: u64,
    ) -> Result<String, String> {
        self.manager
            .provider_call(extension_id, method, arguments_json, None, timeout_ms)
            .map_err(|error| error.to_string())
    }

    /// Returns any pending signed-session verification challenge for an extension.
    pub fn pending_extension_auth_json(&self, extension_id: String) -> Result<String, String> {
        self.manager
            .get_extension_pending_auth_json(extension_id)
            .map_err(|error| error.to_string())
    }

    /// Consumes an OAuth callback state and returns the extension ID that owns it.
    pub fn consume_extension_callback_state(&self, state: String) -> Result<String, String> {
        self.manager
            .environment()
            .consume_callback_state(state)
            .map_err(|error| error.to_string())
    }

    /// Resolves a one-time Mornye callback state to its owning extension ID.
    pub fn resolve_extension_callback_state(&self, state: String) -> Result<String, String> {
        self.manager
            .environment()
            .resolve_callback_state(state)
            .map_err(|error| error.to_string())
    }

    /// Invokes a declared Mornye extension action and validates its JSON success result.
    pub fn invoke_extension_action(
        &self,
        extension_id: String,
        action: String,
    ) -> Result<(), String> {
        let response = self
            .manager
            .invoke_action(extension_id.clone(), action.clone())
            .map_err(|error| error.to_string())?;
        let result: serde_json::Value = serde_json::from_str(&response)
            .map_err(|error| format!("extension action returned invalid JSON: {error}"))?;
        if result.get("success").and_then(serde_json::Value::as_bool) == Some(true) {
            return Ok(());
        }
        let detail = result
            .get("error")
            .and_then(serde_json::Value::as_str)
            .or_else(|| result.get("message").and_then(serde_json::Value::as_str))
            .unwrap_or("extension did not report success");
        Err(format!(
            "extension action '{action}' failed for '{extension_id}': {detail}"
        ))
    }

    /// Completes a device verification grant through Mornye's host-managed session flow.
    pub fn complete_extension_session_grant(
        &self,
        extension_id: String,
        grant: String,
    ) -> Result<(), String> {
        self.manager
            .environment()
            .set_session_grant(extension_id.clone(), grant)
            .map_err(|error| error.to_string())?;
        self.invoke_extension_action(extension_id, "completeGrant".into())
    }

    /// Supplies an OAuth authorization code to the extension auth host.
    pub fn set_extension_auth_code(
        &self,
        extension_id: String,
        code: String,
    ) -> Result<(), String> {
        self.manager
            .environment()
            .set_auth_code(extension_id, code)
            .map_err(|error| error.to_string())
    }

    /// Returns the current native download progress snapshot as JSON.
    pub fn download_progress_json(&self) -> Result<String, String> {
        self.manager
            .environment()
            .download_state()
            .all_progress()
            .map_err(|error| error.to_string())
    }

    /// Waits for progress changes after the supplied sequence cursor.
    /// Call from a blocking worker; the native subscription waits on a condition variable.
    pub fn wait_download_progress_delta(
        &self,
        since: i64,
        timeout_ms: i64,
    ) -> Result<String, String> {
        let subscription = self
            .manager
            .environment()
            .download_state()
            .subscribe_progress()
            .map_err(|error| error.to_string())?;
        subscription
            .wait_delta(since, timeout_ms)
            .map_err(|error| error.to_string())
    }

    /// Call when the owning playback/download service is being destroyed.
    pub fn shutdown(&self) {
        self.manager.shutdown();
    }
}

#[async_trait::async_trait]
impl MornyeDownloadRuntime for MornyeExtensionRuntime {
    async fn quality_available(
        &self,
        provider_id: &str,
        _track_id: &str,
        quality_id: &str,
    ) -> Result<bool, String> {
        let extension = self.installed_extensions()?.into_iter().find(|extension| {
            extension
                .get("id")
                .or_else(|| extension.get("name"))
                .and_then(Value::as_str)
                == Some(provider_id)
        });

        let Some(extension) = extension else {
            return Ok(false);
        };
        if extension.get("enabled") != Some(&Value::Bool(true))
            || extension.get("status").and_then(Value::as_str) != Some("loaded")
            || extension.get("has_download_provider") != Some(&Value::Bool(true))
        {
            return Ok(false);
        }

        Ok(extension
            .get("quality_options")
            .and_then(Value::as_array)
            .is_some_and(|options| {
                options.iter().any(|option| {
                    option
                        .get("id")
                        .and_then(Value::as_str)
                        .is_some_and(|id| id.eq_ignore_ascii_case(quality_id))
                })
            }))
    }

    async fn invoke(
        &self,
        request: ProviderDownloadRequest,
    ) -> Result<ProviderDownloadResult, String> {
        request
            .validate()
            .map_err(|error| format!("invalid Sonora download request: {error:?}"))?;

        let request_json = json!({
            "track_id": request.track_id,
            "quality": request.quality_id,
            "output_path": request.staging_path.to_string_lossy(),
            "item_id": request.item_id,
            "prepared_context": request.prepared_context,
        })
        .to_string();

        let manager = Arc::clone(&self.manager);
        let provider_id = request.provider_id;
        let timeout_ms = self.resolution_timeout_ms;

        let response = task::spawn_blocking(move || {
            manager
                .download(provider_id, request_json, timeout_ms)
                .map_err(|error| error.to_string())
        })
        .await
        .map_err(|error| format!("Mornye download worker failed: {error}"))??;

        serde_json::from_str(&response)
            .map_err(|error| format!("Mornye returned an invalid download result: {error}"))
    }

    async fn cancel(&self, item_id: &str) {
        // Mornye acquires its download lease with this exact ID. Cancellation through
        // the shared environment interrupts the active extension callback and native I/O.
        let _ = self
            .manager
            .environment()
            .download_state()
            .cancel_download(item_id.to_owned());
    }
}

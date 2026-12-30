//! UniFFI boundary for the Android Mornye runtime.
//!
//! JSON keeps provider/download contracts stable across Kotlin and Rust while
//! Mornye remains the owner of extension execution and isolation.

uniffi::setup_scaffolding!();

#[cfg(target_os = "android")]
mod android {
    use std::collections::HashMap;
    use std::path::Path;
    use std::sync::{Arc, Mutex};

    use music::mornye_download::{
        DownloadExecutionError, DownloadSelectionPreference, MornyeDownloadRuntime,
        ProviderDownloadRequest, execute_download_attempts_cancellable,
    };
    use music::mornye_runtime::MornyeExtensionRuntime;

    #[derive(Debug, thiserror::Error, uniffi::Error)]
    pub enum MornyeBridgeError {
        #[error("{details}")]
        Runtime { details: String },
        #[error("{details}")]
        Serialization { details: String },
    }

    impl From<String> for MornyeBridgeError {
        fn from(details: String) -> Self {
            Self::Runtime { details }
        }
    }

    #[derive(uniffi::Object)]
    pub struct MornyeRuntimeBridge {
        runtime: MornyeExtensionRuntime,
        active_downloads: Mutex<HashMap<String, tokio::sync::watch::Sender<bool>>>,
    }

    #[uniffi::export(async_runtime = "tokio")]
    impl MornyeRuntimeBridge {
        #[uniffi::constructor]
        pub fn new(
            source_directory: String,
            data_directory: String,
            master_key: String,
            app_version: String,
            resolution_timeout_ms: u64,
        ) -> Result<Arc<Self>, MornyeBridgeError> {
            let runtime = MornyeExtensionRuntime::new(
                source_directory,
                data_directory,
                master_key,
                app_version,
                resolution_timeout_ms,
            )?;
            Ok(Arc::new(Self {
                runtime,
                active_downloads: Mutex::new(HashMap::new()),
            }))
        }

        pub fn install_package(&self, package_path: String) -> Result<String, MornyeBridgeError> {
            self.runtime
                .install_package(package_path)
                .map_err(Into::into)
        }

        pub fn set_enabled(
            &self,
            extension_id: String,
            enabled: bool,
        ) -> Result<(), MornyeBridgeError> {
            self.runtime
                .set_enabled(extension_id, enabled)
                .map_err(Into::into)
        }

        pub fn download_providers_json(
            &self,
            priority_order: Vec<String>,
        ) -> Result<String, MornyeBridgeError> {
            let providers = self.runtime.download_providers(&priority_order)?;
            serde_json::to_string(&providers).map_err(|error| MornyeBridgeError::Serialization {
                details: error.to_string(),
            })
        }

        /// Lists every installed extension, not only download providers.
        pub fn installed_extensions_json(&self) -> Result<String, MornyeBridgeError> {
            self.runtime
                .installed_extensions_json()
                .map_err(MornyeBridgeError::from)
        }

        /// Searches enabled Mornye metadata providers through the native manager.
        pub fn search_metadata_providers_json(
            &self,
            query: String,
            limit: i64,
            include_extensions: bool,
            item_id: String,
            timeout_ms: u64,
        ) -> Result<String, MornyeBridgeError> {
            self.runtime
                .search_metadata_providers_json(
                    query,
                    limit,
                    include_extensions,
                    item_id,
                    timeout_ms,
                )
                .map_err(MornyeBridgeError::from)
        }

        /// Returns enabled Mornye lyrics providers as a JSON array.
        pub fn enabled_lyrics_providers_json(&self) -> Result<String, MornyeBridgeError> {
            self.runtime
                .enabled_lyrics_providers_json()
                .map_err(MornyeBridgeError::from)
        }

        /// Fetches a result from one installed Mornye lyrics extension.
        pub fn lyrics_from_extension_json(
            &self,
            extension_id: String,
            spotify_id: String,
            track: String,
            artist: String,
            duration_ms: i64,
        ) -> Result<String, MornyeBridgeError> {
            self.runtime
                .lyrics_from_extension_json(extension_id, spotify_id, track, artist, duration_ms)
                .map_err(MornyeBridgeError::from)
        }

        /// Calls a typed metadata, lyrics, search or URL handler on one installed extension.
        pub fn provider_call_json(
            &self,
            extension_id: String,
            method: String,
            arguments_json: String,
            timeout_ms: u64,
        ) -> Result<String, MornyeBridgeError> {
            self.runtime
                .provider_call_json(extension_id, method, arguments_json, timeout_ms)
                .map_err(MornyeBridgeError::from)
        }

        /// Returns a pending signed-session verification challenge, if any.
        pub fn pending_extension_auth_json(
            &self,
            extension_id: String,
        ) -> Result<String, MornyeBridgeError> {
            self.runtime
                .pending_extension_auth_json(extension_id)
                .map_err(MornyeBridgeError::from)
        }

        /// Consumes an OAuth callback state and returns its extension ID.
        pub fn consume_extension_callback_state(
            &self,
            state: String,
        ) -> Result<String, MornyeBridgeError> {
            self.runtime
                .consume_extension_callback_state(state)
                .map_err(MornyeBridgeError::from)
        }

        /// Resolves a Mornye one-time callback state to its extension ID.
        pub fn resolve_extension_callback_state(
            &self,
            state: String,
        ) -> Result<String, MornyeBridgeError> {
            self.runtime
                .resolve_extension_callback_state(state)
                .map_err(MornyeBridgeError::from)
        }

        /// Invokes an extension action and requires an explicit successful JSON response.
        pub fn invoke_extension_action(
            &self,
            extension_id: String,
            action: String,
        ) -> Result<(), MornyeBridgeError> {
            self.runtime
                .invoke_extension_action(extension_id, action)
                .map_err(MornyeBridgeError::from)
        }

        /// Stores a signed-session grant and completes the extension's host action.
        pub fn complete_extension_session_grant(
            &self,
            extension_id: String,
            grant: String,
        ) -> Result<(), MornyeBridgeError> {
            self.runtime
                .complete_extension_session_grant(extension_id, grant)
                .map_err(MornyeBridgeError::from)
        }

        /// Supplies an OAuth authorization code to the extension auth host.
        pub fn set_extension_auth_code(
            &self,
            extension_id: String,
            code: String,
        ) -> Result<(), MornyeBridgeError> {
            self.runtime
                .set_extension_auth_code(extension_id, code)
                .map_err(MornyeBridgeError::from)
        }

        /// Returns a full snapshot of Mornye's native download progress registry.
        pub fn download_progress_json(&self) -> Result<String, MornyeBridgeError> {
            self.runtime
                .download_progress_json()
                .map_err(MornyeBridgeError::from)
        }

        /// Waits for progress changes after a sequence cursor. This call blocks for up
        /// to timeout_ms and must be invoked from a background thread on the Kotlin side.
        pub fn wait_download_progress_delta(
            &self,
            since: i64,
            timeout_ms: i64,
        ) -> Result<String, MornyeBridgeError> {
            self.runtime
                .wait_download_progress_delta(since, timeout_ms)
                .map_err(MornyeBridgeError::from)
        }

        /// Runs Sonora's ranked source/quality fallback pipeline through Mornye.
        ///
        /// The returned path remains inside the host staging root. The caller must run
        /// Sonora's final file validation/probing before publishing it to the library.
        pub async fn execute_download_json(
            &self,
            priority_order: Vec<String>,
            preference_json: String,
            track_id: String,
            item_id: String,
            staging_root: String,
        ) -> Result<String, MornyeBridgeError> {
            let preference: DownloadSelectionPreference = serde_json::from_str(&preference_json)
                .map_err(|error| MornyeBridgeError::Serialization {
                    details: format!("invalid download selection preference: {error}"),
                })?;
            let providers = self
                .runtime
                .download_providers(&priority_order)
                .map_err(MornyeBridgeError::from)?;

            let (cancel_sender, cancel_receiver) = tokio::sync::watch::channel(false);
            {
                let mut active =
                    self.active_downloads
                        .lock()
                        .map_err(|_| MornyeBridgeError::Runtime {
                            details: "download registry is unavailable".into(),
                        })?;
                if active.contains_key(&item_id) {
                    return Err(MornyeBridgeError::Runtime {
                        details: "a download with this item ID is already active".into(),
                    });
                }
                active.insert(item_id.clone(), cancel_sender);
            }

            let result = execute_download_attempts_cancellable(
                &self.runtime,
                &providers,
                &preference,
                &track_id,
                &item_id,
                Path::new(&staging_root),
                Some(cancel_receiver),
            )
            .await;

            if let Ok(mut active) = self.active_downloads.lock() {
                active.remove(&item_id);
            }

            let attempt = match result {
                Ok(attempt) => attempt,
                Err(DownloadExecutionError::VerificationRequired {
                    provider_id,
                    quality_id,
                    message,
                }) => {
                    return Err(MornyeBridgeError::Runtime {
                        details: format!(
                            "verification_required: {provider_id} [{quality_id}]: {message}"
                        ),
                    });
                }
                Err(error) => {
                    return Err(MornyeBridgeError::Runtime {
                        details: format!("download execution failed: {error:?}"),
                    });
                }
            };
            let selection = attempt.selection;
            serde_json::to_string(&serde_json::json!({
                "providerId": selection.provider_id,
                "providerName": selection.provider_name,
                "qualityId": selection.quality_id,
                "qualityLabel": selection.quality_label,
                "qualityKind": selection.quality_kind,
                "usedFallback": selection.used_fallback,
                "fallbackReason": selection.fallback_reason,
                "stagedFile": attempt.staged_file,
                "attemptsMade": attempt.attempts_made,
            }))
            .map_err(|error| MornyeBridgeError::Serialization {
                details: error.to_string(),
            })
        }

        pub async fn invoke_download_json(
            &self,
            request_json: String,
        ) -> Result<String, MornyeBridgeError> {
            let request: ProviderDownloadRequest =
                serde_json::from_str(&request_json).map_err(|error| {
                    MornyeBridgeError::Serialization {
                        details: format!("invalid provider download request: {error}"),
                    }
                })?;
            let result = self
                .runtime
                .invoke(request)
                .await
                .map_err(MornyeBridgeError::from)?;
            serde_json::to_string(&result).map_err(|error| MornyeBridgeError::Serialization {
                details: error.to_string(),
            })
        }

        pub async fn cancel_download(&self, item_id: String) {
            let sender = self
                .active_downloads
                .lock()
                .ok()
                .and_then(|active| active.get(&item_id).cloned());
            if let Some(sender) = sender {
                let _ = sender.send(true);
            }
            self.runtime.cancel(&item_id).await;
        }

        pub fn shutdown(&self) {
            self.runtime.shutdown();
        }
    }
}

#[cfg(target_os = "android")]
pub use android::{MornyeBridgeError, MornyeRuntimeBridge};

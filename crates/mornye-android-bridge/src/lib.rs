//! UniFFI boundary for the Android Mornye runtime.
//!
//! The bridge deliberately exposes JSON at the foreign-language boundary so the
//! Kotlin API does not duplicate Rust provider/download model definitions.

#[cfg(target_os = "android")]
mod android {
    use std::sync::Arc;

    use music::mornye_download::ProviderDownloadRequest;
    use music::mornye_runtime::MornyeExtensionRuntime;
    use music::mornye_download::MornyeDownloadRuntime;

    uniffi::setup_scaffolding!();

    #[derive(uniffi::Object)]
    pub struct MornyeRuntimeBridge {
        runtime: MornyeExtensionRuntime,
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
        ) -> Result<Arc<Self>, String> {
            let runtime = MornyeExtensionRuntime::new(
                source_directory,
                data_directory,
                master_key,
                app_version,
                resolution_timeout_ms,
            )?;
            Ok(Arc::new(Self { runtime }))
        }

        pub fn install_package(&self, package_path: String) -> Result<String, String> {
            self.runtime.install_package(package_path)
        }

        pub fn set_enabled(&self, extension_id: String, enabled: bool) -> Result<(), String> {
            self.runtime.set_enabled(extension_id, enabled)
        }

        pub fn download_providers_json(
            &self,
            priority_order: Vec<String>,
        ) -> Result<String, String> {
            let providers = self.runtime.download_providers(&priority_order)?;
            serde_json::to_string(&providers)
                .map_err(|error| format!("cannot encode Mornye providers: {error}"))
        }

        pub async fn invoke_download_json(&self, request_json: String) -> Result<String, String> {
            let request: ProviderDownloadRequest = serde_json::from_str(&request_json)
                .map_err(|error| format!("invalid provider download request: {error}"))?;
            let result = self.runtime.invoke(request).await?;
            serde_json::to_string(&result)
                .map_err(|error| format!("cannot encode Mornye download result: {error}"))
        }

        pub async fn cancel_download(&self, item_id: String) {
            self.runtime.cancel(&item_id).await;
        }

        pub fn shutdown(&self) {
            self.runtime.shutdown();
        }
    }
}

#[cfg(target_os = "android")]
pub use android::MornyeRuntimeBridge;

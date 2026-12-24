//! UniFFI boundary for the Android Mornye runtime.
//!
//! JSON keeps provider/download contracts stable across Kotlin and Rust while
//! Mornye remains the owner of extension execution and isolation.

uniffi::setup_scaffolding!();

#[cfg(target_os = "android")]
mod android {
    use std::sync::Arc;

    use music::mornye_download::MornyeDownloadRuntime;
    use music::mornye_download::ProviderDownloadRequest;
    use music::mornye_runtime::MornyeExtensionRuntime;

    #[derive(Debug, thiserror::Error, uniffi::Error)]
    pub enum MornyeBridgeError {
        #[error("{message}")]
        Runtime { message: String },
        #[error("{message}")]
        Serialization { message: String },
    }

    impl From<String> for MornyeBridgeError {
        fn from(message: String) -> Self {
            Self::Runtime { message }
        }
    }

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
        ) -> Result<Arc<Self>, MornyeBridgeError> {
            let runtime = MornyeExtensionRuntime::new(
                source_directory,
                data_directory,
                master_key,
                app_version,
                resolution_timeout_ms,
            )?;
            Ok(Arc::new(Self { runtime }))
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
                message: error.to_string(),
            })
        }

        pub async fn invoke_download_json(
            &self,
            request_json: String,
        ) -> Result<String, MornyeBridgeError> {
            let request: ProviderDownloadRequest =
                serde_json::from_str(&request_json).map_err(|error| {
                    MornyeBridgeError::Serialization {
                        message: format!("invalid provider download request: {error}"),
                    }
                })?;
            let result = self
                .runtime
                .invoke(request)
                .await
                .map_err(MornyeBridgeError::from)?;
            serde_json::to_string(&result).map_err(|error| MornyeBridgeError::Serialization {
                message: error.to_string(),
            })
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
pub use android::{MornyeBridgeError, MornyeRuntimeBridge};

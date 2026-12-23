//! Clean-room contract for Mornye-compatible download providers.
//!
//! This module deliberately does not execute extension code. A runtime adapter must invoke the
//! installed extension in an isolated worker, then pass its untrusted result through this
//! contract and the host-owned file finalizer before publishing a download.

use std::path::{Path, PathBuf};

use serde::{Deserialize, Serialize};

pub const DOWNLOAD_PROVIDER_TYPE: &str = "download_provider";

/// A download quality advertised by an extension manifest.
#[derive(Clone, Debug, Deserialize, PartialEq, Eq, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DownloadQualityOption {
    pub id: String,
    #[serde(default)]
    pub kind: String,
    pub label: String,
    #[serde(default)]
    pub description: String,
    /// Provider-specific settings are passed through without interpreting their semantics.
    #[serde(default)]
    pub settings: Vec<serde_json::Value>,
}

impl DownloadQualityOption {
    pub fn validate(&self) -> Result<(), DownloadContractError> {
        if self.id.trim().is_empty() || self.label.trim().is_empty() {
            return Err(DownloadContractError::InvalidQuality);
        }
        if !matches!(
            self.kind.trim().to_ascii_lowercase().as_str(),
            "" | "lossless" | "lossy" | "spatial"
        ) {
            return Err(DownloadContractError::InvalidQualityKind(self.kind.clone()));
        }
        Ok(())
    }
}

/// The subset of a Mornye manifest needed by Sonora's download-provider picker.
#[derive(Clone, Debug, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct DownloadProviderManifest {
    pub name: String,
    #[serde(rename = "type", default)]
    pub types: Vec<String>,
    #[serde(default)]
    pub quality_options: Vec<DownloadQualityOption>,
}

impl DownloadProviderManifest {
    pub fn validate(&self) -> Result<(), DownloadContractError> {
        if self.name.trim().is_empty() {
            return Err(DownloadContractError::MissingProviderId);
        }
        if !self.types.iter().any(|kind| kind == DOWNLOAD_PROVIDER_TYPE) {
            return Err(DownloadContractError::NotDownloadProvider);
        }
        let mut ids = std::collections::HashSet::new();
        for option in &self.quality_options {
            option.validate()?;
            if !ids.insert(option.id.to_ascii_lowercase()) {
                return Err(DownloadContractError::DuplicateQuality(option.id.clone()));
            }
        }
        Ok(())
    }

    /// Return only an exact manifest-advertised quality. Sonora must not invent a FLAC option.
    pub fn quality(&self, id: &str) -> Option<&DownloadQualityOption> {
        self.quality_options
            .iter()
            .find(|option| option.id.eq_ignore_ascii_case(id.trim()))
    }

    pub fn advertises_lossless(&self) -> bool {
        self.quality_options
            .iter()
            .any(|option| option.kind.eq_ignore_ascii_case("lossless"))
    }
}

/// Host-owned request fields passed to an isolated Mornye extension runtime.
#[derive(Clone, Debug, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ProviderDownloadRequest {
    pub provider_id: String,
    pub track_id: String,
    pub quality_id: String,
    /// A unique request ID used for progress/cancellation correlation.
    pub item_id: String,
    /// Host-generated staging destination. Never a user-controlled arbitrary path.
    pub staging_path: PathBuf,
    #[serde(default)]
    pub prepared_context: Option<serde_json::Map<String, serde_json::Value>>,
}

/// The JS callback arguments and request ID used by Mornye's native extension manager.
#[derive(Clone, Debug, PartialEq)]
pub struct MornyeRuntimeInvocation {
    /// Mornye passes this separately to its runtime for progress/cancellation correlation.
    pub item_id: String,
    /// Positional callback arguments: track ID, quality ID, output path, options.
    pub arguments: serde_json::Value,
}

impl ProviderDownloadRequest {
    pub fn invocation(&self, resolution_timeout_ms: u64) -> MornyeRuntimeInvocation {
        let mut options = serde_json::json!({
            "resolutionTimeoutMs": if resolution_timeout_ms == 0 {
                60_000
            } else {
                resolution_timeout_ms.min(300_000)
            }
        });
        if let Some(context) = self
            .prepared_context
            .as_ref()
            .filter(|context| !context.is_empty())
        {
            options["preparedContext"] = serde_json::Value::Object(context.clone());
        }

        MornyeRuntimeInvocation {
            item_id: self.item_id.clone(),
            arguments: serde_json::json!([
                self.track_id,
                self.quality_id,
                self.staging_path.to_string_lossy(),
                options
            ]),
        }
    }

    pub fn validate(&self) -> Result<(), DownloadContractError> {
        if self.provider_id.trim().is_empty()
            || self.track_id.trim().is_empty()
            || self.quality_id.trim().is_empty()
            || self.item_id.trim().is_empty()
        {
            return Err(DownloadContractError::MissingRequestField);
        }
        if !self.staging_path.is_absolute() {
            return Err(DownloadContractError::StagingPathMustBeAbsolute);
        }
        Ok(())
    }
}

/// Untrusted callback result from Mornye's download provider.
#[derive(Clone, Debug, Default, Deserialize, Serialize)]
pub struct ProviderDownloadResult {
    pub success: bool,
    #[serde(default)]
    pub file_path: Option<PathBuf>,
    #[serde(default)]
    pub already_exists: bool,
    #[serde(default)]
    pub audio_codec: Option<String>,
    #[serde(default)]
    pub bit_depth: Option<u16>,
    #[serde(default)]
    pub sample_rate: Option<u32>,
    #[serde(default)]
    pub output_extension: Option<String>,
    #[serde(default)]
    pub actual_extension: Option<String>,
    #[serde(default)]
    pub actual_container: Option<String>,
    #[serde(default)]
    pub requires_container_conversion: bool,
    #[serde(default)]
    pub error_type: Option<String>,
    #[serde(default)]
    pub error_message: Option<String>,
}

impl ProviderDownloadResult {
    /// Resolve the callback's output only if it is a regular file inside the host staging root.
    /// Canonicalization prevents traversal and symlink escapes.
    pub fn staged_file(&self, staging_root: &Path) -> Result<PathBuf, DownloadContractError> {
        if !self.success {
            return Err(DownloadContractError::ProviderFailed(
                self.error_message
                    .clone()
                    .unwrap_or_else(|| "provider reported failure".into()),
            ));
        }
        let candidate = self
            .file_path
            .as_deref()
            .ok_or(DownloadContractError::MissingOutput)?;
        let root = staging_root
            .canonicalize()
            .map_err(|_| DownloadContractError::InvalidStagingRoot)?;
        let file = candidate
            .canonicalize()
            .map_err(|_| DownloadContractError::MissingOutput)?;
        if !file.starts_with(&root) {
            return Err(DownloadContractError::OutputEscapesStaging);
        }
        if !file.is_file() {
            return Err(DownloadContractError::OutputNotRegularFile);
        }
        Ok(file)
    }
}

/// File metadata measured by the host's codec/container probe after download/finalization.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct VerifiedAudioMetadata {
    pub codec: String,
    pub container: String,
    pub bit_depth: Option<u16>,
    pub sample_rate: Option<u32>,
}

impl VerifiedAudioMetadata {
    /// True only when the measured codec is FLAC; filenames and provider labels do not count.
    pub fn is_flac(&self) -> bool {
        self.codec.eq_ignore_ascii_case("flac")
    }
}

/// Download state exposed to UI observers.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum DownloadLifecycle {
    Queued,
    Resolving,
    Downloading,
    Finalizing,
    Completed,
    Failed,
    Cancelled,
}

/// A validated progress snapshot suitable for forwarding to the UI.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DownloadProgress {
    pub bytes_received: u64,
    #[serde(default)]
    pub total_bytes: Option<u64>,
}

impl DownloadProgress {
    pub fn fraction(self) -> Option<f32> {
        self.total_bytes
            .filter(|total| *total > 0)
            .map(|total| (self.bytes_received as f64 / total as f64).clamp(0.0, 1.0) as f32)
    }

    pub fn validate(self) -> Result<(), DownloadContractError> {
        if self
            .total_bytes
            .is_some_and(|total| total == 0 || self.bytes_received > total)
        {
            return Err(DownloadContractError::InvalidProgress);
        }
        Ok(())
    }
}

/// Events emitted by the host download worker for one correlated request.
#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(tag = "event", rename_all = "snake_case")]
pub enum DownloadEvent {
    StateChanged {
        item_id: String,
        state: DownloadLifecycle,
    },
    Progress {
        item_id: String,
        progress: DownloadProgress,
    },
    Message {
        item_id: String,
        message: String,
    },
}

impl DownloadEvent {
    pub fn item_id(&self) -> &str {
        match self {
            Self::StateChanged { item_id, .. }
            | Self::Progress { item_id, .. }
            | Self::Message { item_id, .. } => item_id,
        }
    }

    pub fn validate(&self) -> Result<(), DownloadContractError> {
        if self.item_id().trim().is_empty() {
            return Err(DownloadContractError::MissingRequestField);
        }
        if let Self::Progress { progress, .. } = self {
            progress.validate()?;
        }
        Ok(())
    }
}

/// Enforces the host-owned download lifecycle; provider callbacks cannot mark a file complete.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct DownloadStateMachine {
    state: DownloadLifecycle,
}

impl Default for DownloadStateMachine {
    fn default() -> Self {
        Self::new()
    }
}

impl DownloadStateMachine {
    pub fn new() -> Self {
        Self {
            state: DownloadLifecycle::Queued,
        }
    }

    pub fn state(self) -> DownloadLifecycle {
        self.state
    }

    pub fn transition(&mut self, next: DownloadLifecycle) -> Result<(), DownloadContractError> {
        let allowed = matches!(
            (self.state, next),
            (
                DownloadLifecycle::Queued,
                DownloadLifecycle::Resolving | DownloadLifecycle::Cancelled
            ) | (
                DownloadLifecycle::Resolving,
                DownloadLifecycle::Downloading
                    | DownloadLifecycle::Failed
                    | DownloadLifecycle::Cancelled
            ) | (
                DownloadLifecycle::Downloading,
                DownloadLifecycle::Finalizing
                    | DownloadLifecycle::Failed
                    | DownloadLifecycle::Cancelled
            ) | (
                DownloadLifecycle::Finalizing,
                DownloadLifecycle::Completed
                    | DownloadLifecycle::Failed
                    | DownloadLifecycle::Cancelled
            )
        );
        if !allowed {
            return Err(DownloadContractError::InvalidLifecycleTransition {
                from: self.state,
                to: next,
            });
        }
        self.state = next;
        Ok(())
    }
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub enum DownloadContractError {
    MissingProviderId,
    NotDownloadProvider,
    InvalidQuality,
    InvalidQualityKind(String),
    DuplicateQuality(String),
    MissingRequestField,
    StagingPathMustBeAbsolute,
    ProviderFailed(String),
    MissingOutput,
    InvalidStagingRoot,
    OutputEscapesStaging,
    OutputNotRegularFile,
    InvalidProgress,
    InvalidLifecycleTransition {
        from: DownloadLifecycle,
        to: DownloadLifecycle,
    },
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::fs;

    #[test]
    fn parses_mornye_download_provider_quality_options() {
        let manifest: DownloadProviderManifest = serde_json::from_value(serde_json::json!({
            "name": "sample.downloader",
            "type": ["metadata_provider", "download_provider"],
            "qualityOptions": [
                {"id": "lossless", "kind": "lossless", "label": "Lossless FLAC"},
                {"id": "320", "kind": "lossy", "label": "MP3 320"}
            ]
        }))
        .unwrap();
        manifest.validate().unwrap();
        assert!(manifest.advertises_lossless());
        assert_eq!(manifest.quality("LOSSLESS").unwrap().label, "Lossless FLAC");
        assert!(
            manifest.quality("flac").is_none(),
            "quality IDs must not be guessed"
        );
    }

    #[test]
    fn rejects_metadata_only_provider_and_duplicate_quality_ids() {
        let metadata_only = DownloadProviderManifest {
            name: "metadata.only".into(),
            types: vec!["metadata_provider".into()],
            quality_options: vec![],
        };
        assert_eq!(
            metadata_only.validate(),
            Err(DownloadContractError::NotDownloadProvider)
        );

        let duplicate = DownloadProviderManifest {
            name: "duplicate".into(),
            types: vec![DOWNLOAD_PROVIDER_TYPE.into()],
            quality_options: vec![
                DownloadQualityOption {
                    id: "flac".into(),
                    kind: "lossless".into(),
                    label: "FLAC".into(),
                    description: String::new(),
                    settings: vec![],
                },
                DownloadQualityOption {
                    id: "FLAC".into(),
                    kind: "lossless".into(),
                    label: "Other".into(),
                    description: String::new(),
                    settings: vec![],
                },
            ],
        };
        assert!(matches!(
            duplicate.validate(),
            Err(DownloadContractError::DuplicateQuality(_))
        ));
    }

    #[test]
    fn provider_result_must_resolve_inside_staging_root() {
        let temp = tempfile::tempdir().unwrap();
        let staging = temp.path().join("staging");
        fs::create_dir(&staging).unwrap();
        let audio = staging.join("track.flac");
        fs::write(&audio, b"fixture").unwrap();
        let result = ProviderDownloadResult {
            success: true,
            file_path: Some(audio),
            ..Default::default()
        };
        assert!(result.staged_file(&staging).is_ok());

        let outside = temp.path().join("outside.flac");
        fs::write(&outside, b"fixture").unwrap();
        let escaped = ProviderDownloadResult {
            success: true,
            file_path: Some(outside),
            ..Default::default()
        };
        assert_eq!(
            escaped.staged_file(&staging),
            Err(DownloadContractError::OutputEscapesStaging)
        );
    }

    #[test]
    fn flac_label_does_not_override_measured_codec() {
        let verified = VerifiedAudioMetadata {
            codec: "aac".into(),
            container: "mp4".into(),
            bit_depth: Some(24),
            sample_rate: Some(96000),
        };
        assert!(!verified.is_flac());
    }

    #[test]
    fn download_events_are_correlated_and_progress_is_validated() {
        let event = DownloadEvent::Progress {
            item_id: "download-42".into(),
            progress: DownloadProgress {
                bytes_received: 512,
                total_bytes: None,
            },
        };
        event.validate().unwrap();
        assert_eq!(event.item_id(), "download-42");

        let invalid = DownloadEvent::Progress {
            item_id: "download-42".into(),
            progress: DownloadProgress {
                bytes_received: 20,
                total_bytes: Some(10),
            },
        };
        assert_eq!(
            invalid.validate(),
            Err(DownloadContractError::InvalidProgress)
        );

        let missing_id = DownloadEvent::Message {
            item_id: " ".into(),
            message: "working".into(),
        };
        assert_eq!(
            missing_id.validate(),
            Err(DownloadContractError::MissingRequestField)
        );
    }

    #[test]
    fn lifecycle_requires_host_finalization_before_completion() {
        let mut state = DownloadStateMachine::new();
        assert_eq!(state.state(), DownloadLifecycle::Queued);
        state.transition(DownloadLifecycle::Resolving).unwrap();
        state.transition(DownloadLifecycle::Downloading).unwrap();
        assert!(matches!(
            state.transition(DownloadLifecycle::Completed),
            Err(DownloadContractError::InvalidLifecycleTransition { .. })
        ));
        state.transition(DownloadLifecycle::Finalizing).unwrap();
        state.transition(DownloadLifecycle::Completed).unwrap();
        assert!(matches!(
            state.transition(DownloadLifecycle::Downloading),
            Err(DownloadContractError::InvalidLifecycleTransition { .. })
        ));
    }

    #[test]
    fn progress_rejects_invalid_totals_and_reports_fraction() {
        let progress = DownloadProgress {
            bytes_received: 25,
            total_bytes: Some(100),
        };
        progress.validate().unwrap();
        assert_eq!(progress.fraction(), Some(0.25));
        assert_eq!(
            DownloadProgress {
                bytes_received: 101,
                total_bytes: Some(100),
            }
            .validate(),
            Err(DownloadContractError::InvalidProgress)
        );
        assert_eq!(
            DownloadProgress {
                bytes_received: 0,
                total_bytes: Some(0),
            }
            .validate(),
            Err(DownloadContractError::InvalidProgress)
        );
        assert_eq!(
            DownloadProgress {
                bytes_received: 1024,
                total_bytes: None,
            }
            .fraction(),
            None
        );
    }

    #[test]
    fn validates_request_and_requires_host_staging_path() {
        let request = ProviderDownloadRequest {
            provider_id: "provider".into(),
            track_id: "track".into(),
            quality_id: "lossless".into(),
            item_id: "request-1".into(),
            staging_path: PathBuf::from("relative/file.flac"),
            prepared_context: None,
        };
        assert_eq!(
            request.validate(),
            Err(DownloadContractError::StagingPathMustBeAbsolute)
        );
        let invocation = request.invocation(0);
        assert_eq!(invocation.item_id, "request-1");
        assert_eq!(invocation.arguments[0], "track");
        assert_eq!(invocation.arguments[1], "lossless");
        assert_eq!(invocation.arguments[2], "relative/file.flac");
        assert_eq!(invocation.arguments[3]["resolutionTimeoutMs"], 60_000);
        assert!(invocation.arguments.get("provider_id").is_none());
    }
}

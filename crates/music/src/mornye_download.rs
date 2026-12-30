//! Clean-room contract for Mornye-compatible download providers.
//!
//! This module deliberately does not execute extension code. A runtime adapter must invoke the
//! installed extension in an isolated worker, then pass its untrusted result through this
//! contract and the host-owned file finalizer before publishing a download.

use std::path::{Path, PathBuf};

use serde::{Deserialize, Serialize};

pub const DOWNLOAD_PROVIDER_TYPE: &str = "download_provider";

/// Maximum time spent waiting for an extension worker's cancellation callback.
const CANCEL_CALLBACK_TIMEOUT: std::time::Duration = std::time::Duration::from_secs(5);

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

/// One enabled Mornye download provider and its manifest-advertised options.
#[derive(Clone, Debug, PartialEq, Eq, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DownloadProviderCandidate {
    pub provider_id: String,
    pub provider_name: String,
    /// Lower values are tried first; ties retain the supplied stable order.
    pub priority: u32,
    pub quality_options: Vec<DownloadQualityOption>,
}

/// User's preferred source and advertised quality option.
#[derive(Clone, Debug, Deserialize, PartialEq, Eq, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DownloadSelectionPreference {
    pub provider_id: Option<String>,
    pub quality_id: String,
}

/// The selected provider/quality plus enough information to explain automatic fallback.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct ResolvedDownloadSelection {
    pub provider_id: String,
    pub provider_name: String,
    pub quality_id: String,
    pub quality_label: String,
    pub quality_kind: String,
    pub used_fallback: bool,
    pub fallback_reason: Option<String>,
}

/// Ordered attempts for one track. The runtime advances when a provider cannot resolve
/// the track or fails before producing a valid staged file.
pub fn rank_download_attempts<'a>(
    providers: &'a [DownloadProviderCandidate],
    preference: &DownloadSelectionPreference,
) -> Result<Vec<ResolvedDownloadSelection>, DownloadContractError> {
    if preference.quality_id.trim().is_empty() {
        return Err(DownloadContractError::InvalidQuality);
    }

    let mut ordered = providers.iter().collect::<Vec<_>>();
    ordered.sort_by_key(|provider| provider.priority);
    let preferred = preference.provider_id.as_deref().and_then(|id| {
        ordered
            .iter()
            .position(|provider| provider.provider_id == id)
    });
    let requested_kind = preferred
        .and_then(|index| {
            ordered[index]
                .quality_options
                .iter()
                .find(|option| option.id.eq_ignore_ascii_case(&preference.quality_id))
        })
        .or_else(|| {
            ordered
                .iter()
                .flat_map(|provider| provider.quality_options.iter())
                .find(|option| option.id.eq_ignore_ascii_case(&preference.quality_id))
        })
        .map(|option| option.kind.to_ascii_lowercase());

    let preferred_provider = preferred.map(|index| ordered[index]);
    let mut attempts: Vec<(&DownloadProviderCandidate, &DownloadQualityOption)> = Vec::new();
    let mut add = |provider: &'a DownloadProviderCandidate, option: &'a DownloadQualityOption| {
        if !attempts.iter().any(|(existing_provider, existing_option)| {
            existing_provider.provider_id == provider.provider_id
                && existing_option.id.eq_ignore_ascii_case(&option.id)
        }) {
            attempts.push((provider, option));
        }
    };

    // Preserve the preferred provider only for an exact match. If the requested
    // option is unavailable there, try the next provider for that same option/type
    // before downgrading quality on the preferred source.
    if let Some(provider) = preferred_provider
        && let Some(option) = provider
            .quality_options
            .iter()
            .find(|option| option.id.eq_ignore_ascii_case(&preference.quality_id))
    {
        add(provider, option);
    }
    for provider in &ordered {
        if preferred_provider.is_some_and(|preferred| preferred.provider_id == provider.provider_id)
        {
            continue;
        }
        if let Some(option) = provider
            .quality_options
            .iter()
            .find(|option| option.id.eq_ignore_ascii_case(&preference.quality_id))
        {
            add(provider, option);
        }
    }
    if let Some(kind) = requested_kind.as_deref() {
        for provider in &ordered {
            if preferred_provider
                .is_some_and(|preferred| preferred.provider_id == provider.provider_id)
            {
                continue;
            }
            if let Some(option) = provider
                .quality_options
                .iter()
                .find(|option| option.kind.eq_ignore_ascii_case(kind))
            {
                add(provider, option);
            }
        }
        if let Some(provider) = preferred_provider
            && let Some(option) = provider.quality_options.iter().find(|option| {
                option.kind.eq_ignore_ascii_case(kind)
                    && !option.id.eq_ignore_ascii_case(&preference.quality_id)
            })
        {
            add(provider, option);
        }
    }
    for provider in &ordered {
        if preferred_provider.is_some_and(|preferred| preferred.provider_id == provider.provider_id)
        {
            continue;
        }
        if let Some(option) = provider.quality_options.first() {
            add(provider, option);
        }
    }

    if attempts.is_empty() {
        return Err(DownloadContractError::NoEligibleQuality);
    }

    Ok(attempts.into_iter().map(|(provider, option)| {
        let used_fallback = preference.provider_id.as_deref() != Some(provider.provider_id.as_str())
            || !option.id.eq_ignore_ascii_case(&preference.quality_id);
        ResolvedDownloadSelection {
            provider_id: provider.provider_id.clone(),
            provider_name: provider.provider_name.clone(),
            quality_id: option.id.clone(),
            quality_label: option.label.clone(),
            quality_kind: option.kind.clone(),
            used_fallback,
            fallback_reason: used_fallback.then(|| {
                "The preferred source or audio type was unavailable; selected the next eligible advertised option.".into()
            }),
        }
    }).collect())
}

/// Resolve a preferred source/quality against providers ordered by priority.
///
/// Uses the same source-first ordering as `rank_download_attempts`: exact requested option
/// from the preferred source, then exact option from other sources, same-kind alternatives
/// from other sources, and finally lower advertised options. Provider manifest order is
/// retained as each provider's own best-to-worst ordering.
/// Provider manifest option order is retained as its own best-to-worst ordering.
pub fn resolve_download_selection(
    providers: &[DownloadProviderCandidate],
    preference: &DownloadSelectionPreference,
) -> Result<ResolvedDownloadSelection, DownloadContractError> {
    rank_download_attempts(providers, preference)?
        .into_iter()
        .next()
        .ok_or(DownloadContractError::NoEligibleQuality)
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

/// Host adapter implemented by the isolated Mornye runtime.
#[async_trait::async_trait]
pub trait MornyeDownloadRuntime: Send + Sync {
    /// Checks whether this provider can resolve this track at the requested quality.
    async fn quality_available(
        &self,
        provider_id: &str,
        track_id: &str,
        quality_id: &str,
    ) -> Result<bool, String>;

    /// Invokes the provider with a host-generated staging destination.
    async fn invoke(
        &self,
        request: ProviderDownloadRequest,
    ) -> Result<ProviderDownloadResult, String>;

    /// Requests that the isolated worker stop the invocation correlated by item ID.
    /// Implementations should terminate the worker task and release extension resources.
    async fn cancel(&self, _item_id: &str) {}
}

/// A provider attempt that produced a validated staged file.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct SuccessfulDownloadAttempt {
    pub selection: ResolvedDownloadSelection,
    pub staged_file: PathBuf,
    pub attempts_made: usize,
}

/// Failures retained for diagnostics when every ranked provider attempt fails.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct DownloadAttemptFailure {
    pub provider_id: String,
    pub quality_id: String,
    pub reason: String,
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub enum DownloadExecutionError {
    InvalidStagingRoot,
    InvalidItemId,
    InvalidTrackId,
    NoEligibleQuality,
    Cancelled,
    VerificationRequired {
        provider_id: String,
        quality_id: String,
        message: String,
    },
    AllProvidersFailed(Vec<DownloadAttemptFailure>),
}

/// Execute ranked provider attempts without a cancellation signal.
pub async fn execute_download_attempts<R: MornyeDownloadRuntime>(
    runtime: &R,
    providers: &[DownloadProviderCandidate],
    preference: &DownloadSelectionPreference,
    track_id: &str,
    item_id: &str,
    staging_root: &Path,
) -> Result<SuccessfulDownloadAttempt, DownloadExecutionError> {
    execute_download_attempts_cancellable(
        runtime,
        providers,
        preference,
        track_id,
        item_id,
        staging_root,
        None,
    )
    .await
}

/// Waits until the caller signals cancellation. A dropped sender also cancels the job.
async fn wait_for_download_cancellation(
    cancellation: &mut Option<tokio::sync::watch::Receiver<bool>>,
) {
    let Some(receiver) = cancellation.as_mut() else {
        std::future::pending::<()>().await;
        return;
    };
    loop {
        if *receiver.borrow_and_update() {
            return;
        }
        if receiver.changed().await.is_err() {
            return;
        }
    }
}

/// Returns true when cancellation was signalled or its sender was dropped.
fn download_cancelled(cancellation: &Option<tokio::sync::watch::Receiver<bool>>) -> bool {
    match cancellation {
        None => false,
        Some(receiver) => *receiver.borrow() || receiver.has_changed().is_err(),
    }
}

/// Remove staging data through Tokio's filesystem pool, retrying transient file-lock errors.
async fn remove_staging_dir(path: &Path) {
    for attempt in 0..3u64 {
        match tokio::fs::remove_dir_all(path).await {
            Ok(()) => return,
            Err(error) if error.kind() == std::io::ErrorKind::NotFound => return,
            Err(error) if attempt == 2 => {
                log::warn!(
                    "Could not remove download staging directory {:?}: {}",
                    path,
                    error
                );
            }
            Err(_) => {
                tokio::time::sleep(std::time::Duration::from_millis(50 * (attempt + 1))).await
            }
        }
    }
}

/// Execute provider attempts while observing an optional cancellation signal. Cancellation
/// is terminal: the active extension is asked to stop and its staging directory is removed.
/// A dropped sender also cancels the job. If completion and cancellation are ready together,
/// the biased select gives cancellation priority and discards the completed staged file.
pub async fn execute_download_attempts_cancellable<R: MornyeDownloadRuntime>(
    runtime: &R,
    providers: &[DownloadProviderCandidate],
    preference: &DownloadSelectionPreference,
    track_id: &str,
    item_id: &str,
    staging_root: &Path,
    mut cancellation: Option<tokio::sync::watch::Receiver<bool>>,
) -> Result<SuccessfulDownloadAttempt, DownloadExecutionError> {
    if item_id.trim().is_empty()
        || !item_id.chars().all(|character| {
            character.is_ascii_alphanumeric() || character == '-' || character == '_'
        })
    {
        return Err(DownloadExecutionError::InvalidItemId);
    }
    if track_id.trim().is_empty() {
        return Err(DownloadExecutionError::InvalidTrackId);
    }

    let ranked = rank_download_attempts(providers, preference)
        .map_err(|_| DownloadExecutionError::NoEligibleQuality)?;
    if download_cancelled(&cancellation) {
        return Err(DownloadExecutionError::Cancelled);
    }
    tokio::fs::create_dir_all(staging_root)
        .await
        .map_err(|_| DownloadExecutionError::InvalidStagingRoot)?;
    let canonical_root = staging_root
        .canonicalize()
        .map_err(|_| DownloadExecutionError::InvalidStagingRoot)?;
    let mut failures = Vec::new();

    for (index, selection) in ranked.iter().enumerate() {
        if download_cancelled(&cancellation) {
            return Err(DownloadExecutionError::Cancelled);
        }
        let availability =
            runtime.quality_available(&selection.provider_id, track_id, &selection.quality_id);
        let available = tokio::select! {
            biased;
            _ = wait_for_download_cancellation(&mut cancellation) => {
                return Err(DownloadExecutionError::Cancelled);
            }
            result = availability => match result {
                Ok(available) => available,
                Err(reason) => {
                    failures.push(DownloadAttemptFailure {
                        provider_id: selection.provider_id.clone(),
                        quality_id: selection.quality_id.clone(),
                        reason,
                    });
                    continue;
                }
            }
        };
        if !available {
            failures.push(DownloadAttemptFailure {
                provider_id: selection.provider_id.clone(),
                quality_id: selection.quality_id.clone(),
                reason: "provider cannot resolve this track at the requested quality".into(),
            });
            continue;
        }

        let attempt_root = canonical_root.join(format!("{item_id}-{index}"));
        if tokio::fs::create_dir(&attempt_root).await.is_err() {
            failures.push(DownloadAttemptFailure {
                provider_id: selection.provider_id.clone(),
                quality_id: selection.quality_id.clone(),
                reason: "could not create isolated staging directory".into(),
            });
            continue;
        }
        let request = ProviderDownloadRequest {
            provider_id: selection.provider_id.clone(),
            track_id: track_id.to_owned(),
            quality_id: selection.quality_id.clone(),
            item_id: format!("{item_id}-{index}"),
            staging_path: attempt_root.clone(),
            prepared_context: None,
        };

        if request.validate().is_err() {
            remove_staging_dir(&attempt_root).await;
            failures.push(DownloadAttemptFailure {
                provider_id: selection.provider_id.clone(),
                quality_id: selection.quality_id.clone(),
                reason: "host generated an invalid provider request".into(),
            });
            continue;
        }

        let invocation_id = request.item_id.clone();
        let invocation = runtime.invoke(request);
        let result = tokio::select! {
            biased;
            _ = wait_for_download_cancellation(&mut cancellation) => {
                let _ = tokio::time::timeout(
                    CANCEL_CALLBACK_TIMEOUT,
                    runtime.cancel(&invocation_id),
                )
                .await;
                remove_staging_dir(&attempt_root).await;
                return Err(DownloadExecutionError::Cancelled);
            }
            result = invocation => match result {
                Ok(result) => result,
                Err(reason) => {
                    remove_staging_dir(&attempt_root).await;
                    failures.push(DownloadAttemptFailure {
                        provider_id: selection.provider_id.clone(),
                        quality_id: selection.quality_id.clone(),
                        reason,
                    });
                    continue;
                }
            }
        };
        match result.staged_file(&attempt_root) {
            Ok(staged_file) => {
                return Ok(SuccessfulDownloadAttempt {
                    selection: selection.clone(),
                    staged_file,
                    attempts_made: index + 1,
                });
            }
            Err(error) => {
                remove_staging_dir(&attempt_root).await;
                if result
                    .error_type
                    .as_deref()
                    .is_some_and(|kind| kind.eq_ignore_ascii_case("verification_required"))
                {
                    return Err(DownloadExecutionError::VerificationRequired {
                        provider_id: selection.provider_id.clone(),
                        quality_id: selection.quality_id.clone(),
                        message: result
                            .error_message
                            .clone()
                            .filter(|message| !message.trim().is_empty())
                            .unwrap_or_else(|| "Provider account verification is required".into()),
                    });
                }
                let reason = match (
                    result.error_type.as_deref().filter(|kind| !kind.trim().is_empty()),
                    &error,
                ) {
                    (Some(kind), DownloadContractError::ProviderFailed(message)) => {
                        format!("{kind}: {message}")
                    }
                    _ => format!("{error:?}"),
                };
                failures.push(DownloadAttemptFailure {
                    provider_id: selection.provider_id.clone(),
                    quality_id: selection.quality_id.clone(),
                    reason,
                });
            }
        }
    }

    if download_cancelled(&cancellation) {
        return Err(DownloadExecutionError::Cancelled);
    }

    Err(DownloadExecutionError::AllProvidersFailed(failures))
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
    NoEligibleQuality,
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
    fn preserves_structured_provider_verification_failures() {
        let failure: ProviderDownloadResult = serde_json::from_value(serde_json::json!({
            "success": false,
            "error_type": "verification_required",
            "error_message": "Complete the Amazon account verification flow"
        }))
        .unwrap();
        assert_eq!(failure.error_type.as_deref(), Some("verification_required"));
        assert_eq!(
            failure.error_message.as_deref(),
            Some("Complete the Amazon account verification flow")
        );
    }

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

    fn quality(id: &str, kind: &str, label: &str) -> DownloadQualityOption {
        DownloadQualityOption {
            id: id.into(),
            kind: kind.into(),
            label: label.into(),
            description: String::new(),
            settings: vec![],
        }
    }

    #[test]
    fn download_selection_preference_uses_android_camel_case_fields() {
        let preference: DownloadSelectionPreference =
            serde_json::from_str(r#"{"providerId":"provider-a","qualityId":"flac"}"#).unwrap();
        assert_eq!(preference.provider_id.as_deref(), Some("provider-a"));
        assert_eq!(preference.quality_id, "flac");
    }

    #[test]
    fn prefers_exact_source_then_falls_back_by_provider_priority() {
        let providers = vec![
            DownloadProviderCandidate {
                provider_id: "provider-a".into(),
                provider_name: "Provider A".into(),
                priority: 0,
                quality_options: vec![quality("mp3-320", "lossy", "MP3 320")],
            },
            DownloadProviderCandidate {
                provider_id: "provider-b".into(),
                provider_name: "Provider B".into(),
                priority: 1,
                quality_options: vec![
                    quality("flac", "lossless", "FLAC"),
                    quality("mp3-320", "lossy", "MP3 320"),
                ],
            },
        ];
        let exact = resolve_download_selection(
            &providers,
            &DownloadSelectionPreference {
                provider_id: Some("provider-b".into()),
                quality_id: "flac".into(),
            },
        )
        .unwrap();
        assert_eq!(exact.provider_id, "provider-b");
        assert_eq!(exact.quality_id, "flac");
        assert!(!exact.used_fallback);

        let fallback = resolve_download_selection(
            &providers,
            &DownloadSelectionPreference {
                provider_id: Some("provider-a".into()),
                quality_id: "flac".into(),
            },
        )
        .unwrap();
        assert_eq!(fallback.provider_id, "provider-b");
        assert_eq!(fallback.quality_id, "flac");
        assert!(fallback.used_fallback);
        assert!(fallback.fallback_reason.is_some());
    }

    #[test]
    fn ranks_multiple_provider_attempts_in_fallback_order() {
        let providers = vec![
            DownloadProviderCandidate {
                provider_id: "preferred".into(),
                provider_name: "Preferred".into(),
                priority: 0,
                quality_options: vec![quality("mp3", "lossy", "MP3")],
            },
            DownloadProviderCandidate {
                provider_id: "next".into(),
                provider_name: "Next".into(),
                priority: 1,
                quality_options: vec![
                    quality("flac", "lossless", "FLAC"),
                    quality("mp3", "lossy", "MP3"),
                ],
            },
            DownloadProviderCandidate {
                provider_id: "last".into(),
                provider_name: "Last".into(),
                priority: 2,
                quality_options: vec![quality("aac", "lossy", "AAC")],
            },
        ];
        let attempts = rank_download_attempts(
            &providers,
            &DownloadSelectionPreference {
                provider_id: Some("preferred".into()),
                quality_id: "flac".into(),
            },
        )
        .unwrap();
        assert_eq!(attempts[0].provider_id, "next");
        assert_eq!(attempts[0].quality_id, "flac");
        assert_eq!(attempts[1].provider_id, "last");
        assert_eq!(attempts[1].quality_id, "aac");
        assert_eq!(attempts.len(), 2);
    }

    #[test]
    fn falls_back_to_same_audio_kind_before_lower_priority_type() {
        let providers = vec![
            DownloadProviderCandidate {
                provider_id: "provider-a".into(),
                provider_name: "Provider A".into(),
                priority: 0,
                quality_options: vec![quality("lossless-hi", "lossless", "Lossless High")],
            },
            DownloadProviderCandidate {
                provider_id: "provider-b".into(),
                provider_name: "Provider B".into(),
                priority: 1,
                quality_options: vec![
                    quality("lossless-standard", "lossless", "Lossless"),
                    quality("mp3", "lossy", "MP3"),
                ],
            },
        ];
        let selected = resolve_download_selection(
            &providers,
            &DownloadSelectionPreference {
                provider_id: Some("provider-a".into()),
                quality_id: "flac".into(),
            },
        )
        .unwrap();
        assert_eq!(selected.provider_id, "provider-b");
        assert_eq!(selected.quality_id, "lossless-standard");
        assert!(selected.used_fallback);
    }

    #[test]
    fn reports_when_no_provider_has_an_advertised_quality() {
        let result = resolve_download_selection(
            &[],
            &DownloadSelectionPreference {
                provider_id: Some("provider-a".into()),
                quality_id: "flac".into(),
            },
        );
        assert_eq!(result, Err(DownloadContractError::NoEligibleQuality));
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

    #[cfg(unix)]
    #[test]
    fn provider_result_rejects_symlink_escape_from_staging() {
        use std::os::unix::fs::symlink;

        let temp = tempfile::tempdir().unwrap();
        let staging = temp.path().join("staging");
        fs::create_dir(&staging).unwrap();
        let outside = temp.path().join("outside.flac");
        fs::write(&outside, b"fixture").unwrap();
        let link = staging.join("linked.flac");
        symlink(&outside, &link).unwrap();

        let result = ProviderDownloadResult {
            success: true,
            file_path: Some(link),
            ..Default::default()
        };
        assert_eq!(
            result.staged_file(&staging),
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

    struct MockRuntime {
        available: std::collections::HashSet<String>,
        fail_invoke: std::collections::HashSet<String>,
    }

    #[async_trait::async_trait]
    impl MornyeDownloadRuntime for MockRuntime {
        async fn quality_available(
            &self,
            provider_id: &str,
            _track_id: &str,
            _quality_id: &str,
        ) -> Result<bool, String> {
            Ok(self.available.contains(provider_id))
        }

        async fn invoke(
            &self,
            request: ProviderDownloadRequest,
        ) -> Result<ProviderDownloadResult, String> {
            if self.fail_invoke.contains(&request.provider_id) {
                return Err("mock provider failure".into());
            }
            let output = request.staging_path.join("track.audio");
            fs::write(&output, b"mock audio").map_err(|error| error.to_string())?;
            Ok(ProviderDownloadResult {
                success: true,
                file_path: Some(output),
                ..Default::default()
            })
        }
    }

    struct VerificationRuntime {
        calls: std::sync::Arc<std::sync::atomic::AtomicUsize>,
    }

    #[async_trait::async_trait]
    impl MornyeDownloadRuntime for VerificationRuntime {
        async fn quality_available(
            &self,
            _provider_id: &str,
            _track_id: &str,
            _quality_id: &str,
        ) -> Result<bool, String> {
            Ok(true)
        }

        async fn invoke(
            &self,
            _request: ProviderDownloadRequest,
        ) -> Result<ProviderDownloadResult, String> {
            self.calls.fetch_add(1, std::sync::atomic::Ordering::SeqCst);
            Ok(ProviderDownloadResult {
                success: false,
                error_type: Some("verification_required".into()),
                error_message: Some("Complete the Amazon account verification flow".into()),
                ..Default::default()
            })
        }
    }

    #[tokio::test]
    async fn executor_stops_on_provider_account_verification_instead_of_falling_back() {
        use std::sync::atomic::Ordering;

        let calls = std::sync::Arc::new(std::sync::atomic::AtomicUsize::new(0));
        let runtime = VerificationRuntime { calls: calls.clone() };
        let quality = DownloadQualityOption {
            id: "best".into(),
            kind: "lossless".into(),
            label: "Best available".into(),
            description: String::new(),
            settings: vec![],
        };
        let providers = vec![
            DownloadProviderCandidate {
                provider_id: "amazon".into(),
                provider_name: "Amazon Music".into(),
                priority: 0,
                quality_options: vec![quality.clone()],
            },
            DownloadProviderCandidate {
                provider_id: "fallback".into(),
                provider_name: "Fallback".into(),
                priority: 1,
                quality_options: vec![quality],
            },
        ];
        let preference = DownloadSelectionPreference {
            provider_id: Some("amazon".into()),
            quality_id: "best".into(),
        };
        let staging = tempfile::tempdir().unwrap();

        let error = execute_download_attempts(
            &runtime,
            &providers,
            &preference,
            "ASIN123456",
            "verification-test",
            staging.path(),
        )
        .await
        .unwrap_err();

        assert_eq!(
            error,
            DownloadExecutionError::VerificationRequired {
                provider_id: "amazon".into(),
                quality_id: "best".into(),
                message: "Complete the Amazon account verification flow".into(),
            }
        );
        assert_eq!(calls.load(Ordering::SeqCst), 1);
    }

    struct PendingRuntime {
        started: std::sync::Arc<tokio::sync::Notify>,
        cancelled: std::sync::Arc<std::sync::atomic::AtomicBool>,
    }

    #[async_trait::async_trait]
    impl MornyeDownloadRuntime for PendingRuntime {
        async fn quality_available(
            &self,
            _provider_id: &str,
            _track_id: &str,
            _quality_id: &str,
        ) -> Result<bool, String> {
            Ok(true)
        }

        async fn invoke(
            &self,
            _request: ProviderDownloadRequest,
        ) -> Result<ProviderDownloadResult, String> {
            self.started.notify_one();
            std::future::pending().await
        }

        async fn cancel(&self, _item_id: &str) {
            self.cancelled
                .store(true, std::sync::atomic::Ordering::SeqCst);
        }
    }

    #[tokio::test]
    async fn executor_rejects_cancellation_before_creating_staging_root() {
        let providers = vec![DownloadProviderCandidate {
            provider_id: "provider".into(),
            provider_name: "Provider".into(),
            priority: 0,
            quality_options: vec![quality("flac", "lossless", "FLAC")],
        }];
        let temp = tempfile::tempdir().unwrap();
        let staging = temp.path().join("not-created");
        let runtime = MockRuntime {
            available: ["provider".to_string()].into_iter().collect(),
            fail_invoke: std::collections::HashSet::new(),
        };
        let (sender, receiver) = tokio::sync::watch::channel(true);
        let result = execute_download_attempts_cancellable(
            &runtime,
            &providers,
            &DownloadSelectionPreference {
                provider_id: Some("provider".into()),
                quality_id: "flac".into(),
            },
            "track-pre-cancel",
            "download-pre-cancel",
            &staging,
            Some(receiver),
        )
        .await;
        drop(sender);

        assert_eq!(result, Err(DownloadExecutionError::Cancelled));
        assert!(!staging.exists());
    }

    #[tokio::test]
    async fn executor_treats_dropped_cancellation_sender_as_cancelled() {
        let providers = vec![DownloadProviderCandidate {
            provider_id: "provider".into(),
            provider_name: "Provider".into(),
            priority: 0,
            quality_options: vec![quality("flac", "lossless", "FLAC")],
        }];
        let staging = tempfile::tempdir().unwrap();
        let started = std::sync::Arc::new(tokio::sync::Notify::new());
        let cancelled = std::sync::Arc::new(std::sync::atomic::AtomicBool::new(false));
        let runtime = PendingRuntime {
            started: started.clone(),
            cancelled: cancelled.clone(),
        };
        let (sender, receiver) = tokio::sync::watch::channel(false);
        let task_staging = staging.path().to_path_buf();
        let task = tokio::spawn(async move {
            execute_download_attempts_cancellable(
                &runtime,
                &providers,
                &DownloadSelectionPreference {
                    provider_id: Some("provider".into()),
                    quality_id: "flac".into(),
                },
                "track-dropped-sender",
                "download-dropped-sender",
                &task_staging,
                Some(receiver),
            )
            .await
        });

        started.notified().await;
        drop(sender);

        assert_eq!(task.await.unwrap(), Err(DownloadExecutionError::Cancelled));
        assert!(cancelled.load(std::sync::atomic::Ordering::SeqCst));
        assert_eq!(std::fs::read_dir(staging.path()).unwrap().count(), 0);
    }

    #[tokio::test]
    async fn executor_cancels_active_provider_and_cleans_staging_directory() {
        let providers = vec![DownloadProviderCandidate {
            provider_id: "provider".into(),
            provider_name: "Provider".into(),
            priority: 0,
            quality_options: vec![quality("flac", "lossless", "FLAC")],
        }];
        let staging = tempfile::tempdir().unwrap();
        let started = std::sync::Arc::new(tokio::sync::Notify::new());
        let cancelled = std::sync::Arc::new(std::sync::atomic::AtomicBool::new(false));
        let runtime = std::sync::Arc::new(PendingRuntime {
            started: started.clone(),
            cancelled: cancelled.clone(),
        });
        let (sender, receiver) = tokio::sync::watch::channel(false);
        let task_runtime = runtime.clone();
        let task_staging = staging.path().to_path_buf();
        let task = tokio::spawn(async move {
            execute_download_attempts_cancellable(
                task_runtime.as_ref(),
                &providers,
                &DownloadSelectionPreference {
                    provider_id: Some("provider".into()),
                    quality_id: "flac".into(),
                },
                "track-cancel",
                "download-cancel",
                &task_staging,
                Some(receiver),
            )
            .await
        });

        started.notified().await;
        sender.send(true).unwrap();

        assert_eq!(task.await.unwrap(), Err(DownloadExecutionError::Cancelled));
        assert!(cancelled.load(std::sync::atomic::Ordering::SeqCst));
        assert_eq!(std::fs::read_dir(staging.path()).unwrap().count(), 0);
    }

    #[tokio::test]
    async fn executor_skips_unavailable_provider_and_returns_actual_fallback() {
        let providers = vec![
            DownloadProviderCandidate {
                provider_id: "preferred".into(),
                provider_name: "Preferred".into(),
                priority: 0,
                quality_options: vec![quality("mp3", "lossy", "MP3")],
            },
            DownloadProviderCandidate {
                provider_id: "lossless-source".into(),
                provider_name: "Lossless Source".into(),
                priority: 1,
                quality_options: vec![quality("flac", "lossless", "FLAC")],
            },
        ];
        let runtime = MockRuntime {
            available: ["lossless-source".to_string()].into_iter().collect(),
            fail_invoke: std::collections::HashSet::new(),
        };
        let staging = tempfile::tempdir().unwrap();
        let result = execute_download_attempts(
            &runtime,
            &providers,
            &DownloadSelectionPreference {
                provider_id: Some("preferred".into()),
                quality_id: "flac".into(),
            },
            "track-1",
            "download-1",
            staging.path(),
        )
        .await
        .unwrap();

        assert_eq!(result.selection.provider_id, "lossless-source");
        assert_eq!(result.selection.quality_id, "flac");
        assert!(result.selection.used_fallback);
        assert_eq!(result.attempts_made, 1);
        assert!(result.staged_file.is_file());
    }

    #[tokio::test]
    async fn executor_rejects_blank_track_id_before_provider_invocation() {
        let providers = vec![DownloadProviderCandidate {
            provider_id: "provider".into(),
            provider_name: "Provider".into(),
            priority: 0,
            quality_options: vec![quality("flac", "lossless", "FLAC")],
        }];
        let staging = tempfile::tempdir().unwrap();
        let runtime = MockRuntime {
            available: ["provider".to_string()].into_iter().collect(),
            fail_invoke: std::collections::HashSet::new(),
        };
        let result = execute_download_attempts(
            &runtime,
            &providers,
            &DownloadSelectionPreference {
                provider_id: Some("provider".into()),
                quality_id: "flac".into(),
            },
            " ",
            "download-invalid-track",
            staging.path(),
        )
        .await;
        assert_eq!(result, Err(DownloadExecutionError::InvalidTrackId));
        assert_eq!(std::fs::read_dir(staging.path()).unwrap().count(), 0);
    }

    struct EscapingRuntime;

    #[async_trait::async_trait]
    impl MornyeDownloadRuntime for EscapingRuntime {
        async fn quality_available(
            &self,
            _provider_id: &str,
            _track_id: &str,
            _quality_id: &str,
        ) -> Result<bool, String> {
            Ok(true)
        }

        async fn invoke(
            &self,
            _request: ProviderDownloadRequest,
        ) -> Result<ProviderDownloadResult, String> {
            Ok(ProviderDownloadResult {
                success: true,
                file_path: Some(PathBuf::from("/tmp/sonora-outside-provider-output")),
                ..Default::default()
            })
        }
    }

    #[tokio::test]
    async fn executor_rejects_outside_file_and_cleans_failed_staging_attempt() {
        let providers = vec![DownloadProviderCandidate {
            provider_id: "untrusted".into(),
            provider_name: "Untrusted".into(),
            priority: 0,
            quality_options: vec![quality("flac", "lossless", "FLAC")],
        }];
        let staging = tempfile::tempdir().unwrap();
        let result = execute_download_attempts(
            &EscapingRuntime,
            &providers,
            &DownloadSelectionPreference {
                provider_id: Some("untrusted".into()),
                quality_id: "flac".into(),
            },
            "track-escape",
            "download-escape",
            staging.path(),
        )
        .await;
        assert!(matches!(
            result,
            Err(DownloadExecutionError::AllProvidersFailed(_))
        ));
        assert!(!staging.path().join("download-escape-0").exists());
    }

    #[tokio::test]
    async fn executor_advances_after_provider_invocation_failure() {
        let providers = vec![
            DownloadProviderCandidate {
                provider_id: "first".into(),
                provider_name: "First".into(),
                priority: 0,
                quality_options: vec![quality("flac", "lossless", "FLAC")],
            },
            DownloadProviderCandidate {
                provider_id: "second".into(),
                provider_name: "Second".into(),
                priority: 1,
                quality_options: vec![quality("flac", "lossless", "FLAC")],
            },
        ];
        let runtime = MockRuntime {
            available: ["first".to_string(), "second".to_string()]
                .into_iter()
                .collect(),
            fail_invoke: ["first".to_string()].into_iter().collect(),
        };
        let staging = tempfile::tempdir().unwrap();
        let result = execute_download_attempts(
            &runtime,
            &providers,
            &DownloadSelectionPreference {
                provider_id: Some("first".into()),
                quality_id: "flac".into(),
            },
            "track-2",
            "download-2",
            staging.path(),
        )
        .await
        .unwrap();

        assert_eq!(result.selection.provider_id, "second");
        assert_eq!(result.attempts_made, 2);
        assert!(result.staged_file.is_file());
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

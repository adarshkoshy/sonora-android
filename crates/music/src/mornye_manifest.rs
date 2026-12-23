//! Mornye extension manifest parsing and validation.
//!
//! This preserves the extension-facing manifest fields needed by the native host while keeping
//! download ranking on the smaller DownloadProviderManifest contract.

use std::collections::HashSet;

use crate::mornye_download::{DownloadProviderManifest, DownloadQualityOption};
use serde::{Deserialize, Serialize};
use serde_json::{Map, Value};

#[derive(Clone, Debug, Default, Deserialize, PartialEq, Eq, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct MornyeExtensionPermissions {
    #[serde(default)]
    pub network: Option<Vec<String>>,
    #[serde(default)]
    pub storage: bool,
    #[serde(default)]
    pub file: bool,
    #[serde(default)]
    pub allow_http: bool,
}

#[derive(Clone, Debug, Deserialize, PartialEq, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct MornyeExtensionSetting {
    pub key: String,
    #[serde(rename = "type")]
    pub kind: String,
    pub label: String,
    #[serde(default)]
    pub description: String,
    #[serde(default)]
    pub required: bool,
    #[serde(default)]
    pub secret: bool,
    #[serde(default)]
    pub default: Option<Value>,
    #[serde(default)]
    pub options: Vec<String>,
    #[serde(default)]
    pub action: String,
    #[serde(default)]
    pub grants_network: bool,
}

/// Parsed Mornye manifest. Unknown extension-specific fields are retained in extra.
#[derive(Clone, Debug, Deserialize, PartialEq, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct MornyeExtensionManifest {
    pub name: String,
    #[serde(default)]
    pub display_name: String,
    #[serde(default)]
    pub version: String,
    #[serde(default)]
    pub description: String,
    #[serde(rename = "type", default)]
    pub types: Vec<String>,
    #[serde(default)]
    pub permissions: MornyeExtensionPermissions,
    #[serde(default)]
    pub settings: Vec<MornyeExtensionSetting>,
    #[serde(default)]
    pub quality_options: Vec<DownloadQualityOption>,
    #[serde(default)]
    pub capabilities: Map<String, Value>,
    #[serde(flatten)]
    pub extra: Map<String, Value>,
}

impl MornyeExtensionManifest {
    pub fn validate(&self) -> Result<(), MornyeManifestError> {
        if self.name.trim().is_empty() {
            return Err(MornyeManifestError::MissingName);
        }
        let mut setting_keys = HashSet::new();
        for setting in &self.settings {
            if setting.key.trim().is_empty()
                || setting.kind.trim().is_empty()
                || setting.label.trim().is_empty()
            {
                return Err(MornyeManifestError::InvalidSetting);
            }
            if !setting_keys.insert(setting.key.to_ascii_lowercase()) {
                return Err(MornyeManifestError::DuplicateSetting(setting.key.clone()));
            }
        }
        let mut quality_ids = HashSet::new();
        for option in &self.quality_options {
            option
                .validate()
                .map_err(|_| MornyeManifestError::InvalidQuality(option.id.clone()))?;
            if !quality_ids.insert(option.id.to_ascii_lowercase()) {
                return Err(MornyeManifestError::DuplicateQuality(option.id.clone()));
            }
        }
        Ok(())
    }

    pub fn is_download_provider(&self) -> bool {
        self.types
            .iter()
            .any(|kind| kind.eq_ignore_ascii_case("download_provider"))
    }

    pub fn download_provider_manifest(
        &self,
    ) -> Result<DownloadProviderManifest, MornyeManifestError> {
        self.validate()?;
        if !self.is_download_provider() {
            return Err(MornyeManifestError::NotDownloadProvider);
        }
        Ok(DownloadProviderManifest {
            name: self.name.clone(),
            types: self.types.clone(),
            quality_options: self.quality_options.clone(),
        })
    }
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub enum MornyeManifestError {
    MissingName,
    InvalidSetting,
    DuplicateSetting(String),
    InvalidQuality(String),
    DuplicateQuality(String),
    NotDownloadProvider,
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_realistic_mornye_download_manifest_fields() {
        let manifest: MornyeExtensionManifest = serde_json::from_value(serde_json::json!({
            "name": "sample.downloader",
            "displayName": "Sample Downloader",
            "version": "1.2.3",
            "description": "Test provider",
            "type": ["metadata_provider", "download_provider"],
            "permissions": {
                "network": ["api.example.test"], "storage": true, "file": true, "allowHttp": false
            },
            "settings": [{
                "key": "apiKey", "type": "text", "label": "API key", "required": true, "secret": true
            }],
            "qualityOptions": [{
                "id": "lossless", "kind": "lossless", "label": "Lossless",
                "description": "Provider-advertised lossless option",
                "settings": [{"key": "region", "type": "select", "label": "Region"}]
            }],
            "capabilities": {"accountDownloadMode": true},
            "futureMornyeField": {"retained": true}
        })).unwrap();

        manifest.validate().unwrap();
        assert_eq!(manifest.display_name, "Sample Downloader");
        assert_eq!(
            manifest.permissions.network.as_deref(),
            Some(&["api.example.test".to_owned()][..])
        );
        assert!(manifest.settings[0].secret);
        assert_eq!(manifest.extra["futureMornyeField"]["retained"], true);
        let download = manifest.download_provider_manifest().unwrap();
        assert_eq!(download.quality_options[0].id, "lossless");
    }

    #[test]
    fn rejects_metadata_only_extensions_as_download_sources() {
        let manifest: MornyeExtensionManifest = serde_json::from_value(serde_json::json!({
            "name": "metadata.only", "type": ["metadata_provider"]
        }))
        .unwrap();
        assert_eq!(
            manifest.download_provider_manifest(),
            Err(MornyeManifestError::NotDownloadProvider)
        );
    }

    #[test]
    fn rejects_duplicate_setting_and_quality_ids() {
        let duplicate_settings: MornyeExtensionManifest =
            serde_json::from_value(serde_json::json!({
                "name": "duplicate.settings", "type": ["download_provider"],
                "settings": [
                    {"key": "token", "type": "text", "label": "Token"},
                    {"key": "TOKEN", "type": "password", "label": "Token"}
                ]
            }))
            .unwrap();
        assert_eq!(
            duplicate_settings.validate(),
            Err(MornyeManifestError::DuplicateSetting("TOKEN".into()))
        );

        let duplicate_qualities: MornyeExtensionManifest =
            serde_json::from_value(serde_json::json!({
                "name": "duplicate.qualities", "type": ["download_provider"],
                "qualityOptions": [
                    {"id": "flac", "kind": "lossless", "label": "FLAC"},
                    {"id": "FLAC", "kind": "lossless", "label": "Other FLAC"}
                ]
            }))
            .unwrap();
        assert_eq!(
            duplicate_qualities.validate(),
            Err(MornyeManifestError::DuplicateQuality("FLAC".into()))
        );
    }

    #[test]
    fn tolerates_missing_optional_manifest_sections() {
        let manifest: MornyeExtensionManifest = serde_json::from_value(serde_json::json!({
            "name": "minimal.extension", "type": ["metadata_provider"]
        }))
        .unwrap();
        manifest.validate().unwrap();
        assert!(manifest.permissions.network.is_none());
        assert!(manifest.settings.is_empty());
        assert!(manifest.quality_options.is_empty());
    }
}

package org.sonora.android.provider

data class ProviderAccount(val id: String, val displayName: String, val baseUrl: String, val username: String? = null)
data class ProviderExtension(val name: String, val versions: List<Int>)
data class ProviderServerInfo(val serverType: String?, val serverVersion: String?, val apiVersion: String, val openSubsonic: Boolean, val extensions: List<ProviderExtension>)
data class RemoteSong(val id: String, val title: String, val artist: String?, val album: String?, val durationSeconds: Long?, val coverArtId: String?)
data class RemoteArtist(val id: String, val name: String, val albumCount: Int?)
data class RemoteAlbum(val id: String, val name: String, val artist: String?, val songCount: Int?, val coverArtId: String?)

sealed class ProviderResult<out T> {
    data class Success<T>(val value: T) : ProviderResult<T>()
    data class Failure(val error: ProviderError) : ProviderResult<Nothing>()
}
sealed class ProviderError(message: String) : Exception(message) {
    data class InvalidConfiguration(val detail: String) : ProviderError(detail)
    data class Network(val detail: String) : ProviderError(detail)
    data class Authentication(val detail: String) : ProviderError(detail)
    data class Api(val code: Int, val detail: String) : ProviderError(detail)
    data class InvalidResponse(val detail: String) : ProviderError(detail)
}

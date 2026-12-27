package org.sonora.android.provider

import android.content.Context
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource

/**
 * Media3 bridge for opaque Navidrome queue URIs.
 *
 * MediaItems retain only sonora-provider:///<account>/<song>. Credentials are
 * resolved immediately before each network open and are sent in a form POST body.
 */
class ProviderDataSourceFactory(
    context: Context,
    private val repository: NavidromeProviderRepository,
    baseDataSourceFactory: DataSource.Factory = DefaultDataSource.Factory(context)
) : DataSource.Factory {
    private val delegate = ResolvingDataSource.Factory(baseDataSourceFactory) { dataSpec ->
        val request = repository.streamRequest(dataSpec.uri)
            ?: if (dataSpec.uri.scheme == ProviderStreamRequestFactory.URI_SCHEME) {
                throw IllegalStateException("Provider account is unavailable or stream URI is invalid")
            } else {
                return@Factory dataSpec
            }

        dataSpec.buildUpon()
            .setUri(request.uri)
            .setHttpMethod(DataSpec.HTTP_METHOD_POST)
            .setHttpBody(request.body)
            .setHttpRequestHeaders(
                dataSpec.httpRequestHeaders + ("Content-Type" to "application/x-www-form-urlencoded; charset=UTF-8")
            )
            .build()
    }

    override fun createDataSource(): DataSource = delegate.createDataSource()
}

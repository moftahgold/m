package ly.zadalmuslim.app.network

import ly.zadalmuslim.app.BuildConfig
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Shared OkHttp client provider for the entire application.
 *
 * All repositories derive their scoped clients via [clientWithTimeouts],
 * reusing the same underlying [ConnectionPool] and [okhttp3.Dispatcher]
 * to minimize memory footprint, TLS handshakes, and background threads.
 */
object NetworkModule {
    val DEFAULT_USER_AGENT: String =
        "ZadAlMuslimAndroid/${BuildConfig.VERSION_NAME} (+https://ly.zadalmuslim.app)"

    val baseClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Returns a lightweight derived [OkHttpClient] sharing [baseClient]'s connection pool
     * and dispatcher with caller-specific connect/read timeouts.
     */
    fun clientWithTimeouts(
        connectTimeoutSeconds: Long,
        readTimeoutSeconds: Long
    ): OkHttpClient = baseClient.newBuilder()
        .connectTimeout(connectTimeoutSeconds, TimeUnit.SECONDS)
        .readTimeout(readTimeoutSeconds, TimeUnit.SECONDS)
        .build()
}

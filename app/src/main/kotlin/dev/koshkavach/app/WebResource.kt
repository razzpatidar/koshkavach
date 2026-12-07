package dev.koshkavach.app

import io.smallrye.common.annotation.NonBlocking
import jakarta.inject.Singleton
import jakarta.ws.rs.GET
import jakarta.ws.rs.Path
import jakarta.ws.rs.QueryParam
import jakarta.ws.rs.core.HttpHeaders
import jakarta.ws.rs.core.Response
import java.nio.charset.StandardCharsets
import java.util.zip.CRC32

@Path("/")
@Singleton
class WebResource {
    private val css = loadBytes("web/styles.css")
    private val js = loadBytes("web/app.js")
    private val assetVersion = computeVersion(css, js)
    private val indexHtml = String(loadBytes("web/index.html"), StandardCharsets.UTF_8)
        .replace("href=\"styles.css\"", "href=\"styles.css?v=$assetVersion\"")
        .replace("src=\"app.js\"", "src=\"app.js?v=$assetVersion\"")
        .toByteArray(StandardCharsets.UTF_8)

    private val assets = mapOf(
        "index.html" to Asset(indexHtml, "text/html; charset=utf-8"),
        "styles.css" to Asset(css, "text/css; charset=utf-8"),
        "app.js" to Asset(js, "application/javascript; charset=utf-8")
    )

    @GET
    @NonBlocking
    fun index(): Response = asset("index.html")

    @GET
    @Path("/index.html")
    @NonBlocking
    fun indexHtml(): Response = asset("index.html")

    @GET
    @Path("/styles.css")
    @NonBlocking
    fun styles(@QueryParam("v") version: String?): Response = asset("styles.css", version)

    @GET
    @Path("/app.js")
    @NonBlocking
    fun appJs(@QueryParam("v") version: String?): Response = asset("app.js", version)

    @GET
    @Path("/favicon.ico")
    @NonBlocking
    fun favicon(): Response = Response.noContent().build()

    private fun asset(name: String, version: String? = null): Response {
        val item = assets[name] ?: return Response.status(Response.Status.NOT_FOUND).build()
        val cache = if (name != "index.html" && version == assetVersion) {
            "public, max-age=31536000, immutable"
        } else {
            "no-store, no-cache, must-revalidate"
        }
        return Response.ok(item.bytes, item.contentType)
            .header(HttpHeaders.CACHE_CONTROL, cache)
            .build()
    }

    private fun loadBytes(path: String): ByteArray {
        val loader = Thread.currentThread().contextClassLoader ?: javaClass.classLoader
        return loader.getResourceAsStream(path)?.use { it.readAllBytes() }
            ?: error("missing web resource: $path")
    }

    private fun computeVersion(vararg blobs: ByteArray): String {
        val crc = CRC32()
        blobs.forEach { crc.update(it) }
        return crc.value.toString(16)
    }

    private class Asset(val bytes: ByteArray, val contentType: String)
}

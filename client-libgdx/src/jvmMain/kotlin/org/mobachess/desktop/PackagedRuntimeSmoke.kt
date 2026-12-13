package org.mobachess.desktop

import org.mobachess.ClientBrand
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.g2d.freetype.FreeType
import com.badlogic.gdx.utils.GdxNativesLoader
import org.lwjgl.glfw.GLFW
import java.nio.file.Files
import java.nio.file.Path
import javax.net.ssl.SSLContext
import org.mobachess.settings.ClientLaunchConfig

/** Проверка настоящего launcher и JNI без окна: стандартный CI может не предоставлять OpenGL. */
object PackagedRuntimeSmoke {
    const val SUCCESS = "PACKAGED_RUNTIME_SMOKE_PASSED"

    fun run() {
        val launchConfig = ClientLaunchConfig.load()
        println("PACKAGED_RUNTIME: client mode = " + launchConfig.mode)
        check(Runtime.version().feature() == 21) { "Expected bundled Java 21" }
        check(Files.isRegularFile(Path.of(System.getProperty("java.home"), "lib", "modules")))
        GdxNativesLoader.load()
        println("PACKAGED_RUNTIME: LibGDX JNI loaded")
        val image = resource("art/environments/default/foregrounds/board.png")
        val pixmap = Pixmap(image, 0, image.size)
        try { check(pixmap.width > 0 && pixmap.height > 0) }
        finally { pixmap.dispose() }
        for (path in ClientBrand.windowIcons) {
            val bytes = resource(path)
            val icon = Pixmap(bytes, 0, bytes.size)
            try {
                check(icon.width == icon.height && icon.width > 0) { "Invalid window icon: $path" }
            } finally {
                icon.dispose()
            }
        }
        val font = resource("fonts/NotoSans-Regular.ttf")
        val library = FreeType.initFreeType()
        try {
            val face = library.newMemoryFace(font, font.size, 0)
            try {
                check(face.setPixelSizes(0, 88))
                check(face.getCharIndex('Ж'.code) != 0)
                check(face.loadChar('Ж'.code, FreeType.FT_LOAD_RENDER))
                check(face.glyph.bitmap.width > 0)
            } finally { face.dispose() }
        } finally { library.dispose() }
        println("PACKAGED_RUNTIME: PNG and Cyrillic font decoded")
        check(!GLFW.glfwGetVersionString().isNullOrBlank())
        println("PACKAGED_RUNTIME: GLFW native library loaded (no window requested)")
        check(SSLContext.getDefault().createSSLEngine().supportedProtocols.contains("TLSv1.3"))
        val report = Path.of(requireNotNull(System.getProperty("mobachess.runtimeSmokeReport")))
        Files.writeString(report, "$SUCCESS\n")
        println(SUCCESS)
    }

    private fun resource(name: String): ByteArray =
        requireNotNull(PackagedRuntimeSmoke::class.java.classLoader.getResourceAsStream(name)) {
            "Packaged resource missing: $name"
        }.use { it.readBytes() }
}

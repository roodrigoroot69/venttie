package audio

import javax.sound.sampled.AudioSystem
import java.io.File

/**
 * Whether a file is a decodable audio clip on this JVM. Used to validate an
 * imported sound before we accept it (spec: reject unsupported/unreadable files
 * with a clear message). We only claim support for what [AudioSystem] can open
 * out of the box — the WAV/AIFF/AU family — since that adds no dependencies.
 */
object AudioSupport {
    fun isSupported(file: File): Boolean =
        try {
            AudioSystem.getAudioInputStream(file).close()
            true
        } catch (_: Throwable) {
            false
        }
}

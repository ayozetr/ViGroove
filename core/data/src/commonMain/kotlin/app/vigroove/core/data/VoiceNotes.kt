package app.vigroove.core.data

/**
 * Reconoce **notas de voz y audios de mensajería** para que no acaben en la biblioteca de música.
 *
 * El motivo: los audios de WhatsApp son `.opus`, que es un formato de música perfectamente legítimo (lo usa
 * YouTube Music), así que **quitar `.opus` del escáner no es la respuesta** — dejaría fuera música de
 * verdad. Lo que los distingue no es el contenedor, es de dónde salen y cómo se llaman.
 *
 * Se filtra por dos señales, y basta con una:
 *  - El **nombre**, que en estas apps sigue un patrón fijo (`PTT-20260905-WA0001.opus`: *push to talk*).
 *  - La **carpeta**, cuando se conoce la ruta. Solo carpetas de mensajería, que son inequívocas: nadie
 *    guarda su discografía en `WhatsApp/Media/WhatsApp Audio`. A propósito NO se incluyen cosas como
 *    "Grabaciones" o "Recordings", donde sí puede haber música propia.
 */
object VoiceNotes {
    private val namePatterns = listOf(
        // WhatsApp: PTT = nota de voz grabada; AUD = audio enviado/reenviado. Ambos con fecha + WA<n>.
        Regex("""^PTT-\d{8}(-WA\d+)?""", RegexOption.IGNORE_CASE),
        Regex("""^AUD-\d{8}-WA\d+""", RegexOption.IGNORE_CASE),
        // Telegram.
        Regex("""^voice[_-]""", RegexOption.IGNORE_CASE),
        Regex("""^audio_\d{4}-\d{2}-\d{2}""", RegexOption.IGNORE_CASE),
        // Signal.
        Regex("""^signal-\d{4}-\d{2}-\d{2}""", RegexOption.IGNORE_CASE)
    )

    private val folderHints = listOf(
        "whatsapp audio",
        "whatsapp voice notes",
        "whatsapp/media/whatsapp audio",
        "telegram audio",
        "telegram/telegram audio",
        "signal/audio"
    )

    /**
     * ¿Es [fileName] una nota de voz o un audio de mensajería?
     *
     * [path] es opcional: si se pasa la ruta completa, también se mira la carpeta. Las barras se normalizan
     * para que valga igual en Windows.
     */
    fun isVoiceNote(fileName: String, path: String? = null): Boolean {
        val name = fileName.substringAfterLast('/').substringAfterLast('\\')
        if (namePatterns.any { it.containsMatchIn(name) }) return true

        val normalised = path?.replace('\\', '/')?.lowercase() ?: return false
        return folderHints.any { it in normalised }
    }
}

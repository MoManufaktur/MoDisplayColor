package de.momanufaktur.modisplaycolor

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * „Wie wirken Farben?“ – Hinweise zur Wirkung von Lichtfarben auf Schlaf und Wachheit,
 * mit Quellen aus der Schlaf- und Chronobiologie-Forschung.
 */
class ColorInfoActivity : Activity() {

    private val bg = Color.parseColor("#111418")
    private val card = Color.parseColor("#1B1F24")
    private val fg = Color.parseColor("#ECEFF1")
    private val muted = Color.parseColor("#9AA4AE")
    private val link = Color.parseColor("#F4A0B2")

    private var launchedExternal = false

    private data class Effect(val name: String, val color: Int, val rating: String, val text: String, val refs: String)
    private data class Source(val no: Int, val cite: String, val url: String)

    private val effects = listOf(
        Effect(
            "Rot", 0xFFE00000.toInt(), "Abends am günstigsten",
            "Langwelliges rotes Licht wird von den Sehzellen, die die innere Uhr steuern, kaum wahrgenommen. " +
                "Es bremst das Schlafhormon Melatonin am wenigsten. Wichtig: Rot macht nicht aktiv müde – " +
                "es stört nur am wenigsten beim Müdewerden.", "[3] [4]"
        ),
        Effect(
            "Nachtlicht / Orange, Sepia", 0xFFFF8C00.toInt(), "Abends gut geeignet",
            "Warme Töne nehmen einen großen Teil des Blauanteils heraus. In Studien unterdrückte warmes Licht " +
                "Melatonin deutlich weniger als kaltes, bläuliches Licht.", "[1] [3] [5]"
        ),
        Effect(
            "Gelb", 0xFFFFD200.toInt(), "Abends geeignet",
            "Gelb filtert Blau heraus, lässt aber Grün durch. Grün wirkt noch etwas auf die innere Uhr, " +
                "deutlich schwächer als Blau.", "[3]"
        ),
        Effect(
            "Grün", 0xFF00C853.toInt(), "Mittel",
            "Grünes Licht (um 525 nm) unterdrückte Melatonin in Studien noch deutlich, " +
                "aber weniger als Blau. Abends eher nicht die erste Wahl.", "[3]"
        ),
        Effect(
            "Blau, Violett", 0xFF2962FF.toInt(), "Macht wacher – abends meiden",
            "Die innere Uhr reagiert am stärksten auf blaues Licht (um 460–480 nm). Es unterdrückt Melatonin, " +
                "macht wacher und erhöht Puls und Körpertemperatur. Tagsüber kann das gewollt sein, " +
                "vor dem Schlafen ist es ungünstig.", "[1] [2]"
        ),
        Effect(
            "Farben dämpfen (Grau), Nur dunkler", 0xFF808080.toInt(), "Weniger Licht insgesamt",
            "Grau und Abdunkeln machen das Bild ruhiger und weniger grell und senken die Lichtmenge insgesamt. " +
                "Weniger Licht wirkt schwächer auf die innere Uhr. Den Blauanteil nimmt Grau aber nicht gezielt heraus.",
            "[5]"
        ),
    )

    private val sources = listOf(
        Source(1, "Cajochen C. et al. (2005): High sensitivity of human melatonin, alertness, thermoregulation, and heart rate to short wavelength light. J Clin Endocrinol Metab 90(3):1311–1316.",
            "https://pubmed.ncbi.nlm.nih.gov/15585546/"),
        Source(2, "Chellappa S.L. et al. (2011): Non-visual effects of light on melatonin, alertness and cognitive performance: can blue-enriched light keep us alert? PLoS One 6(1):e16429.",
            "https://doi.org/10.1371/journal.pone.0016429"),
        Source(3, "Wright H.R., Lack L.C. (2001): Effect of light wavelength on suppression and phase delay of the melatonin rhythm. Chronobiol Int 18(5):801–808.",
            "https://pubmed.ncbi.nlm.nih.gov/11763987/"),
        Source(4, "Ho Mien I. et al. (2014): Effects of exposure to intermittent versus continuous red light on human circadian rhythms, melatonin suppression, and pupillary constriction. PLoS One 9(5):e96532.",
            "https://pmc.ncbi.nlm.nih.gov/articles/PMC4010506/"),
        Source(5, "Lee S.-I. et al. (2018): Melatonin suppression and sleepiness in children exposed to blue-enriched white LED lighting at night. Physiol Rep (2018).",
            "https://doi.org/10.14814/phy2.13942"),
        Source(6, "Higuchi S. et al. (2014): Influence of light at night on melatonin suppression in children. J Clin Endocrinol Metab 99(9):3298–3303.",
            "https://pubmed.ncbi.nlm.nih.gov/24840814/"),
        Source(7, "Duraccio K.M. et al. (2021): Does iPhone Night Shift mitigate negative effects of smartphone use on sleep outcomes in emerging adults? Sleep Health (2021).",
            "https://doi.org/10.1016/j.sleh.2021.03.005"),
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        setContentView(build())
    }

    override fun onResume() {
        super.onResume()
        launchedExternal = false
        if (ParentLock.isEnabled(this) && !MainActivity.unlocked) finish()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !isFinishing && !launchedExternal) MainActivity.unlocked = false
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun text(t: String, color: Int = fg, size: Float = 14f, bold: Boolean = false) = TextView(this).apply {
        text = t
        setTextColor(color)
        textSize = size
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setLineSpacing(0f, 1.15f)
        setPadding(0, dp(3), 0, dp(3))
    }

    private fun section(root: LinearLayout): LinearLayout {
        val s = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply { cornerRadius = dp(16).toFloat(); setColor(card) }
        }
        root.addView(s, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })
        return s
    }

    private fun build(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(32))
        }
        root.addView(text("Wie wirken Farben?", fg, 26f, true))
        root.addView(text(
            "Licht wirkt nicht nur auf das Sehen. Spezielle Sehzellen im Auge (mit dem Farbstoff Melanopsin) " +
                "melden dem Gehirn, ob Tag oder Nacht ist. Sie reagieren am stärksten auf blaues Licht. " +
                "Abends bremst Licht deshalb das Schlafhormon Melatonin – blaues am meisten, rotes am wenigsten.",
            muted, 14f
        ).apply { setPadding(0, dp(8), 0, dp(16)) })

        effects.forEach { e ->
            val s = section(root)
            val head = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            head.addView(View(this).apply {
                background = GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setColor(e.color) }
            }, LinearLayout.LayoutParams(dp(20), dp(20)).apply { rightMargin = dp(10) })
            head.addView(text(e.name, fg, 17f, true))
            s.addView(head)
            s.addView(text(e.rating, link, 14f, true))
            s.addView(text(e.text, fg, 14f))
            s.addView(text("Quellen: ${e.refs}", muted, 12f))
        }

        val kids = section(root)
        kids.addView(text("Kinder reagieren stärker", fg, 17f, true))
        kids.addView(text(
            "Kinder haben größere Pupillen und klarere Augenlinsen. Bei gleichem Licht am Abend war die " +
                "Melatonin-Unterdrückung bei Kindern etwa doppelt so stark wie bei Erwachsenen. " +
                "Bläuliches, kaltes Licht machte Kinder dabei weniger müde als warmes.", fg, 14f
        ))
        kids.addView(text("Quellen: [5] [6]", muted, 12f))

        val honest = section(root)
        honest.addView(text("Ehrlich gesagt: Ein Filter allein ist kein Schlafmittel", fg, 17f, true))
        honest.addView(text(
            "In einer Studie mit 167 jungen Erwachsenen schliefen Nutzer mit Nachtmodus nicht besser als ohne. " +
                "Besser schliefen die, die in der letzten Stunde vor dem Schlafen gar nicht aufs Handy schauten. " +
                "Spannende Inhalte, Helligkeit und Bildschirmzeit spielen also mindestens so eine große Rolle " +
                "wie die Farbe.\n\nFür den Abend heißt das: warme Farbe (Rot, Nachtlicht, Sepia) plus Abdunkeln " +
                "nutzen – und die letzte Stunde vor dem Schlafen möglichst bildschirmfrei.", fg, 14f
        ))
        honest.addView(text("Quelle: [7]", muted, 12f))

        val note = section(root)
        note.addView(text("Hinweis", fg, 15f, true))
        note.addView(text(
            "Diese Informationen fassen Forschungsergebnisse zusammen und ersetzen keine ärztliche Beratung. " +
                "Bei Schlafproblemen, Reizüberflutung oder Lichtempfindlichkeit eures Kindes sprecht bitte mit " +
                "der Kinderärztin oder dem Kinderarzt.", muted, 13f
        ))

        val src = section(root)
        src.addView(text("Quellen (antippen zum Öffnen)", fg, 17f, true))
        sources.forEach { s ->
            src.addView(text("[${s.no}] ${s.cite}", link, 13f).apply {
                setPadding(0, dp(8), 0, dp(8))
                setOnClickListener { open(s.url) }
            })
        }

        return ScrollView(this).apply {
            setBackgroundColor(bg)
            addView(root)
        }
    }

    private fun open(url: String) {
        try {
            launchedExternal = true
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            Toast.makeText(this, "Kein Browser gefunden", Toast.LENGTH_SHORT).show()
        }
    }
}

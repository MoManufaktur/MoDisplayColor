package de.momanufaktur.modisplaycolor

import android.app.Activity
import android.os.Bundle
import android.widget.Toast

/** Durchsichtige Seite für EXIT aus Benachrichtigung oder Kachel: fragt Passwort ab und beendet alles. */
class ExitActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Prefs.isExited(this)) {
            Toast.makeText(this, "MoDisplayColor ist bereits beendet", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        ParentGate.confirm(
            this,
            "MoDisplayColor beenden?",
            "Filter, Statistik und Benachrichtigung werden komplett beendet – bis die App wieder geöffnet wird.",
            onOk = {
                ParentGate.exitEverything(this)
                Toast.makeText(this, "MoDisplayColor beendet", Toast.LENGTH_SHORT).show()
                finishAndRemoveTask()
            },
            onCancel = {
                Stats.inc(this, "exit_abgelehnt")
                finishAndRemoveTask()
            }
        )
    }
}

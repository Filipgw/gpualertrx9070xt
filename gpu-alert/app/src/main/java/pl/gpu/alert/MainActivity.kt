package pl.gpu.alert

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.*
import android.widget.*
import androidx.work.*
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class MainActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)

        WorkManager.getInstance(this).enqueueUniquePeriodicWork("check", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<CheckWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build())

        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 160, 48, 48) }
        val status = TextView(this).apply { text = "Szukam: $QUERY (co ok. 15 min)"; textSize = 18f }
        fun button(label: String, action: () -> Unit) =
            box.addView(Button(this).apply { text = label; setOnClickListener { action() } })

        box.addView(status)
        button("Sprawdź teraz") {
            status.text = "Sprawdzam…"
            thread { val result = check(applicationContext); runOnUiThread { status.text = result } }
        }
        button("Otwórz Allegro (najnowsze)") {
            startActivity(Intent(Intent.ACTION_VIEW,
                Uri.parse("https://allegro.pl/listing?order=n&string=" + Uri.encode(QUERY))))
        }
        setContentView(box)
    }
}

package aether.android.mirror

import android.content.Context
import android.content.Intent
import java.text.Collator

/** Um app do celular que pode ser aberto e espelhado. */
data class InstalledApp(val packageName: String, val label: String)

object InstalledApps {
    /** Apps com ícone na tela inicial, em ordem alfabética, sem o próprio Aether. Bloqueante. */
    fun load(context: Context): List<InstalledApp> {
        val pm = context.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val order = Collator.getInstance()
        return pm.queryIntentActivities(launcher, 0)
            .filter { it.activityInfo.packageName != context.packageName }
            .distinctBy { it.activityInfo.packageName }
            .map { InstalledApp(it.activityInfo.packageName, it.activityInfo.applicationInfo.loadLabel(pm).toString()) }
            .sortedWith { a, b -> order.compare(a.label, b.label) }
    }

    /** Abre o app. Devolve false se ele foi removido ou não pode ser aberto. */
    fun open(context: Context, packageName: String): Boolean {
        val i = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        return runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }
}

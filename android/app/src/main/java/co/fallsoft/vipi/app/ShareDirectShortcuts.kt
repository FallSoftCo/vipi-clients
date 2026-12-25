package co.fallsoft.vipi.app

import android.content.Context
import android.content.Intent
import androidx.core.app.Person
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import co.fallsoft.vipi.media.ShareTargetEntry

/**
 * Publishes Direct Share dynamic shortcuts strictly for trusted contacts, Groups v2, and "Me".
 * Wiped atomically via [clearAllShortcuts] on sign-out and account deletion.
 */
internal object ShareDirectShortcuts {
    private const val SHORTCUT_CATEGORY_SHARE = "co.fallsoft.vipi.category.SHARE_TARGET"
    private const val MAX_DYNAMIC_SHORTCUTS = 8
    const val EXTRA_DIRECT_SHARE_TARGET_ID = "co.fallsoft.vipi.extra.DIRECT_SHARE_TARGET_ID"

    fun updateTrustedShortcuts(context: Context, targets: List<ShareTargetEntry>) {
        val maxAllowed =
            minOf(
                MAX_DYNAMIC_SHORTCUTS,
                ShortcutManagerCompat.getMaxShortcutCountPerActivity(context).coerceAtLeast(0),
            )
        if (maxAllowed == 0) return
        val prioritized =
            targets.sortedWith(compareByDescending<ShareTargetEntry> { it.isMe }).take(maxAllowed)
        val shortcuts = prioritized.mapIndexed { index, target ->
            val person =
                Person.Builder()
                    .setName(target.displayName)
                    .setKey(target.id)
                    .setImportant(target.isMe)
                    .build()
            val intent =
                Intent()
                    .setClassName(context, "co.fallsoft.vipi.MainActivity")
                    .setAction(Intent.ACTION_VIEW)
                    .putExtra(EXTRA_DIRECT_SHARE_TARGET_ID, target.id)
            ShortcutInfoCompat.Builder(context, shortcutIdFor(target.id))
                .setShortLabel(target.displayName.take(24))
                .setLongLabel(target.displayName)
                .setRank(index)
                .setCategories(setOf(SHORTCUT_CATEGORY_SHARE))
                .setPerson(person)
                .setLongLived(true)
                .setIntent(intent)
                .build()
        }
        ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts)
    }

    fun clearAllShortcuts(context: Context) {
        ShortcutManagerCompat.removeAllDynamicShortcuts(context)
    }

    private fun shortcutIdFor(targetId: String): String = "share-target-$targetId"
}

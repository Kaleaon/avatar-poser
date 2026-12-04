package app.avatarposer

import android.content.Context

/**
 * Persists user-favorited character pose IDs in SharedPreferences across app sessions.
 */
class FavoritePosesStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    fun getFavoriteIds(): Set<String> {
        val stored = prefs.getStringSet(KEY_FAVORITE_IDS, emptySet())
        return if (stored == null) emptySet() else HashSet(stored)
    }

    fun toggleFavorite(poseId: String): Set<String> {
        val updated = HashSet(getFavoriteIds())
        if (!updated.add(poseId)) {
            updated.remove(poseId)
        }
        prefs.edit().putStringSet(KEY_FAVORITE_IDS, HashSet(updated)).apply()
        return updated
    }

    companion object {
        private const val PREFS_NAME = "avatar_poser_prefs"
        private const val KEY_FAVORITE_IDS = "favorite_pose_ids"
    }
}

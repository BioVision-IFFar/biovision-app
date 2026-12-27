package br.edu.iffar.biovision.data.local

import android.content.Context
import android.content.SharedPreferences

// Read-only legacy session data keeps existing local recordings accessible after migration.
class SessionManager(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("biovision_session", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_USER_EMAIL = "user_email"
        private const val KEY_AUTH_TOKEN = "auth_token"
        private const val KEY_USER_ID = "user_id"
    }

    fun clearSession() {
        prefs.edit().clear().apply()
    }

    fun getUserEmail(): String? = prefs.getString(KEY_USER_EMAIL, null)

    fun getAuthToken(): String? = prefs.getString(KEY_AUTH_TOKEN, null)

    fun getUserId(): String? = prefs.getString(KEY_USER_ID, null)

}

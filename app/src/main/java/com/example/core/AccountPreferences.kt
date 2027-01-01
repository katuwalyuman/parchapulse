package com.example.core

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// Left out of backups in res/xml, because the sign-up screen says these details stay on the phone.
private val Context.accountDataStore: DataStore<Preferences> by preferencesDataStore(name = "parchapulse_account")

enum class AccountKind { USER, HOSPITAL, DRIVER }

/** What a person chose and filled in at sign-up. [kind] is null until they have. */
data class Account(val kind: AccountKind? = null, val phone: String = "", val city: String = "")

/** Keeps the kind of account for each signed-in person who uses this phone. */
class AccountPreferences(private val context: Context) {
    private fun kindKey(uid: String) = stringPreferencesKey("kind_$uid")
    private fun phoneKey(uid: String) = stringPreferencesKey("phone_$uid")
    private fun cityKey(uid: String) = stringPreferencesKey("city_$uid")

    fun account(uid: String): Flow<Account> = context.accountDataStore.data.map { saved ->
        Account(
            kind = AccountKind.entries.firstOrNull { it.name == saved[kindKey(uid)] },
            phone = saved[phoneKey(uid)].orEmpty(),
            city = saved[cityKey(uid)].orEmpty(),
        )
    }

    suspend fun save(uid: String, account: Account) {
        context.accountDataStore.edit { saved ->
            if (account.kind == null) saved.remove(kindKey(uid)) else saved[kindKey(uid)] = account.kind.name
            saved[phoneKey(uid)] = account.phone.trim()
            saved[cityKey(uid)] = account.city.trim()
        }
    }
}

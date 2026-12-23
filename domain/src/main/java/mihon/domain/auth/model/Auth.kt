package mihon.domain.auth.model

import kotlinx.coroutines.flow.Flow

sealed interface Auth {

    val id: Long

    val authSession: Flow<AuthSession?>

    fun logout()

    interface OAuth : Auth {

        fun getOAuthUrl(state: String): String

        suspend fun onOAuthCallback(data: Map<String, String>)
    }
}

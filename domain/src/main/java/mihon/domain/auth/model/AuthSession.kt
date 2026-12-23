package mihon.domain.auth.model

import kotlinx.serialization.Serializable

@Serializable
data class AuthSession(
    val credentials: String,
    val authExpired: Boolean = false,
    val authRevoked: Boolean = false,
)

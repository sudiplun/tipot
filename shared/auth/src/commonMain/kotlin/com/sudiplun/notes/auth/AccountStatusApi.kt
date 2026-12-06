package com.sudiplun.notes.auth

import com.sudiplun.notes.core.MapCodec
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

interface AccountStatusApi {
    suspend fun fetchStorageBytes(userId: String): Long

    suspend fun fetchLatestPlan(userId: String): RemotePlan?
}

@Serializable
data class RemoteStorageRow(
    @SerialName("b2_size")
    val b2Size: Long = 0L,
)

@Serializable
data class RemotePlan(
    @SerialName("b2_limit")
    val b2Limit: Long = 0L,
    @SerialName("expires_at")
    val expiresAt: Long = 0L,
)

class SupabaseAccountStatusApi(private val supabase: SupabaseClient) : AccountStatusApi {

    override suspend fun fetchStorageBytes(userId: String): Long =
        supabase.from(STORAGE_TABLE)
            .select(Columns.list("b2_size")) {
                filter { eq("id", userId) }
            }
            .decodeSingleOrNull<RemoteStorageRow>()
            ?.b2Size ?: 0L

    override suspend fun fetchLatestPlan(userId: String): RemotePlan? =
        supabase.from(PLANS_TABLE)
            .select(Columns.list("b2_limit", "expires_at")) {
                filter { eq("user_id", userId) }
                order("expires_at", Order.DESCENDING)
                limit(1)
            }
            .decodeSingleOrNull<RemotePlan>()

    private companion object {
        const val STORAGE_TABLE = "storage"
        const val PLANS_TABLE = "plans"
    }
}

object AccountStatusHelper {
    fun buildPlanStatus(
        usedBytes: Long,
        plan: RemotePlan?,
        keyType: KeyType?,
        now: Long = MapCodec.nowUtc(),
    ): PlanStatus {
        val hasPlan = plan != null
        val total = (plan?.b2Limit ?: 0L).coerceAtLeast(if (hasPlan) 1L else 0L)
        val expired = plan != null && plan.expiresAt < now
        return PlanStatus(
            usedStorageBytes = usedBytes,
            totalStorageBytes = total,
            expiresAt = plan?.expiresAt,
            hasPlan = hasPlan,
            planExpired = expired,
            keyType = keyType,
        )
    }
}

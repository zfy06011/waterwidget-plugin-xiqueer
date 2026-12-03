package com.water.widget.plugin.xiqueer

import com.water.widget.plugin.xiqueer.api.GatewayClient
import com.water.widget.plugin.xiqueer.api.XiqueerApiImpl
import com.water.widget.plugin.xiqueer.model.ApiError
import com.water.widget.plugin.xiqueer.model.ApiResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class PublicConfigurationTest {
    @Test
    fun `unconfigured authenticated requests fail closed`() = runBlocking {
        assumeTrue(BuildConfig.XQ_ENVELOPE_KEY.isBlank() && BuildConfig.XQ_ENCRYPTED_SECRET.isBlank())
        val session = object : XiqueerApiImpl.SessionHolder {
            override fun token() = "sample-token"
            override fun userId() = "sample-user"
            override fun uuid() = "sample-uuid"
            override fun userType() = "STU"
            override fun serviceUrl() = "http://127.0.0.1:1"
            override fun save(token: String, userId: String, uuid: String, userType: String, serviceUrl: String?) {
                error("The unconfigured request must not save a session")
            }
        }
        val result = XiqueerApiImpl(GatewayClient(), session).getSemesters()
        assertTrue(result is ApiResult.Error)
        assertEquals(ApiError.FEATURE_DISABLED, (result as ApiResult.Error).code)
    }
}

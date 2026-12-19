package run.otium.setup

import android.Manifest
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test

class GrantsTest {
    @Test
    fun appAskingForLocalNetworkGetsItOnAndroid17() {
        // arrange
        val requested = listOf(Manifest.permission.INTERNET, Grants.ACCESS_LOCAL_NETWORK)
        // act
        val granted = Grants.forApp(sdk = 37, requested = requested)
        // assert
        assertThat(granted).containsExactly(Manifest.permission.POST_NOTIFICATIONS, Grants.ACCESS_LOCAL_NETWORK)
    }

    @Test
    fun localNetworkIsSkippedBeforeAndroid17() {
        // arrange
        val requested = listOf(Grants.ACCESS_LOCAL_NETWORK)
        // act
        val granted = Grants.forApp(sdk = 36, requested = requested)
        // assert
        assertThat(granted).containsExactly(Manifest.permission.POST_NOTIFICATIONS)
    }
}

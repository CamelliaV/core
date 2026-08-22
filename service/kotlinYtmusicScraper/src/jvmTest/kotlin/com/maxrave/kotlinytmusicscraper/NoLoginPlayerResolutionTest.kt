package com.maxrave.kotlinytmusicscraper

import com.maxrave.kotlinytmusicscraper.models.ResponseContext
import com.maxrave.kotlinytmusicscraper.models.response.PlayerResponse
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

class NoLoginPlayerResolutionTest {
    @Test
    fun usesNewPipeBeforePoTokenForNoLoginPlayback() =
        runBlocking {
            val response = playerResponse()
            val calls = mutableListOf<String>()

            val result =
                YouTube().resolveNoLoginPlayerResponse(
                    newPipePlayer = {
                        calls += "newPipe"
                        response
                    },
                    poTokenPlayer = {
                        calls += "poToken"
                        null
                    },
                )

            assertEquals(response, result)
            assertEquals(listOf("newPipe"), calls)
        }

    @Test
    fun fallsBackToPoTokenWhenNewPipeHasNoPlayableResponse() =
        runBlocking {
            val response = playerResponse()
            val calls = mutableListOf<String>()

            val result =
                YouTube().resolveNoLoginPlayerResponse(
                    newPipePlayer = {
                        calls += "newPipe"
                        null
                    },
                    poTokenPlayer = {
                        calls += "poToken"
                        response
                    },
                )

            assertEquals(response, result)
            assertEquals(listOf("newPipe", "poToken"), calls)
        }

    private fun playerResponse(): PlayerResponse =
        PlayerResponse(
            responseContext = ResponseContext(serviceTrackingParams = null),
            playabilityStatus = PlayerResponse.PlayabilityStatus(status = "OK", reason = null),
            playerConfig = null,
            streamingData = null,
            videoDetails = null,
            playbackTracking = null,
            captions = null,
        )
}

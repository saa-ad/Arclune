package com.arclune.core.common

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ResultTest {

    @Test
    fun resultSuccess_containsData() {
        val result: Result<String> = Result.Success("arclune")
        assertThat(result).isInstanceOf(Result.Success::class.java)
        assertThat((result as Result.Success).data).isEqualTo("arclune")
    }

    @Test
    fun resultError_containsExceptionAndMessage() {
        val exception = IllegalStateException("Test error")
        val result: Result<String> = Result.Error(exception)
        assertThat(result).isInstanceOf(Result.Error::class.java)
        assertThat((result as Result.Error).message).isEqualTo("Test error")
    }

    @Test
    fun resultMap_transformsSuccessValue() {
        val result: Result<Int> = Result.Success(42)
        val mapped = result.map { it * 2 }
        assertThat(mapped).isEqualTo(Result.Success(84))
    }

    @Test
    fun resultMap_preservesError() {
        val exception = RuntimeException("Boom")
        val result: Result<Int> = Result.Error(exception)
        val mapped = result.map { it * 2 }
        assertThat(mapped).isInstanceOf(Result.Error::class.java)
    }
}

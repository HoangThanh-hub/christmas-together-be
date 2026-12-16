package com.christmastogether.be.common;

import com.christmastogether.be.exception.BusinessException;
import com.christmastogether.be.exception.ErrorCode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CoordinateValidatorTest {

    @Test
    void shouldNormalizeValidCoordinatesAndNormalVector() {
        CoordinateValidator.NormalizedCoordinates result = CoordinateValidator.validateAndNormalize(
                1.5, 2.25, -1.5,
                3.0, 0.0, 4.0
        );

        assertEquals(1.5, result.positionX(), 1e-6);
        assertEquals(2.25, result.positionY(), 1e-6);
        assertEquals(-1.5, result.positionZ(), 1e-6);
        assertEquals(0.6, result.normalX(), 1e-6);
        assertEquals(0.0, result.normalY(), 1e-6);
        assertEquals(0.8, result.normalZ(), 1e-6);
    }

    @Test
    void shouldAcceptBoundaryCoordinates() {
        CoordinateValidator.NormalizedCoordinates result = CoordinateValidator.validateAndNormalize(
                -3.5, 0.0, 3.5,
                0.0, 0.0, 0.001
        );

        assertEquals(-3.5, result.positionX(), 1e-6);
        assertEquals(0.0, result.positionY(), 1e-6);
        assertEquals(3.5, result.positionZ(), 1e-6);
        assertEquals(1.0, result.normalZ(), 1e-6);
    }

    @Test
    void shouldRejectOutOfRangeCoordinates() {
        BusinessException xEx = assertThrows(BusinessException.class, () ->
                CoordinateValidator.validateAndNormalize(3.51, 1.0, 0.0, 0.0, 0.0, 1.0));
        assertEquals(ErrorCode.VALIDATION_ERROR, xEx.getErrorCode());

        BusinessException yLowEx = assertThrows(BusinessException.class, () ->
                CoordinateValidator.validateAndNormalize(0.0, -0.01, 0.0, 0.0, 0.0, 1.0));
        assertEquals(ErrorCode.VALIDATION_ERROR, yLowEx.getErrorCode());

        BusinessException yHighEx = assertThrows(BusinessException.class, () ->
                CoordinateValidator.validateAndNormalize(0.0, 5.51, 0.0, 0.0, 0.0, 1.0));
        assertEquals(ErrorCode.VALIDATION_ERROR, yHighEx.getErrorCode());

        BusinessException zEx = assertThrows(BusinessException.class, () ->
                CoordinateValidator.validateAndNormalize(0.0, 1.0, -3.51, 0.0, 0.0, 1.0));
        assertEquals(ErrorCode.VALIDATION_ERROR, zEx.getErrorCode());
    }

    @Test
    void shouldRejectNonFiniteValues() {
        BusinessException nanEx = assertThrows(BusinessException.class, () ->
                CoordinateValidator.validateAndNormalize(Double.NaN, 1.0, 0.0, 0.0, 0.0, 1.0));
        assertEquals(ErrorCode.VALIDATION_ERROR, nanEx.getErrorCode());

        BusinessException infEx = assertThrows(BusinessException.class, () ->
                CoordinateValidator.validateAndNormalize(0.0, 1.0, 0.0, Double.POSITIVE_INFINITY, 0.0, 1.0));
        assertEquals(ErrorCode.VALIDATION_ERROR, infEx.getErrorCode());
    }

    @Test
    void shouldRejectNearZeroNormalVector() {
        BusinessException ex = assertThrows(BusinessException.class, () ->
                CoordinateValidator.validateAndNormalize(0.0, 1.0, 0.0, 0.0005, 0.0, 0.0));
        assertEquals(ErrorCode.VALIDATION_ERROR, ex.getErrorCode());
    }
}

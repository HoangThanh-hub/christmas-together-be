package com.christmastogether.be.common;

import com.christmastogether.be.exception.BusinessException;
import com.christmastogether.be.exception.ErrorCode;

/**
 * Kiểm tra và chuẩn hóa tọa độ 3D + vector pháp tuyến theo quy ước cây thông chuẩn (cao 5.0 đơn vị).
 */
public final class CoordinateValidator {

    public static final double MIN_XZ = -3.5;
    public static final double MAX_XZ = 3.5;
    public static final double MIN_Y = 0.0;
    public static final double MAX_Y = 5.5;
    public static final double MIN_NORMAL_LENGTH = 0.001;

    private CoordinateValidator() {
    }

    public static NormalizedCoordinates validateAndNormalize(
            Double positionX,
            Double positionY,
            Double positionZ,
            Double normalX,
            Double normalY,
            Double normalZ
    ) {
        if (!isFinite(positionX) || !isFinite(positionY) || !isFinite(positionZ)
                || !isFinite(normalX) || !isFinite(normalY) || !isFinite(normalZ)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Tọa độ và vector pháp tuyến phải là số thực hữu hạn");
        }

        if (positionX < MIN_XZ || positionX > MAX_XZ || positionZ < MIN_XZ || positionZ > MAX_XZ) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Tọa độ X và Z phải nằm trong khoảng -3.5 đến 3.5");
        }

        if (positionY < MIN_Y || positionY > MAX_Y) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Tọa độ Y phải nằm trong khoảng 0 đến 5.5");
        }

        double length = Math.sqrt(normalX * normalX + normalY * normalY + normalZ * normalZ);
        if (!Double.isFinite(length) || length < MIN_NORMAL_LENGTH) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Độ lớn vector pháp tuyến phải tối thiểu 0.001");
        }

        return new NormalizedCoordinates(
                positionX,
                positionY,
                positionZ,
                normalX / length,
                normalY / length,
                normalZ / length
        );
    }

    private static boolean isFinite(Double value) {
        return value != null && Double.isFinite(value);
    }

    public record NormalizedCoordinates(
            double positionX,
            double positionY,
            double positionZ,
            double normalX,
            double normalY,
            double normalZ
    ) {
    }
}

package com.christmastogether.be.exception;

/**
 * Ngoại lệ nghiệp vụ chuẩn của hệ thống, ánh xạ trực tiếp tới ErrorCode và HTTP status.
 */
public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;

    public BusinessException(ErrorCode errorCode) {
        super(errorCode.getDefaultMessage());
        this.errorCode = errorCode;
    }

    public BusinessException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }
}

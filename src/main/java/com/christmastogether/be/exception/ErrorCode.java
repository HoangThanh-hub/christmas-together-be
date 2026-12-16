package com.christmastogether.be.exception;

import org.springframework.http.HttpStatus;

/**
 * Danh mục mã lỗi chuẩn của hệ thống.
 */
public enum ErrorCode {
    VALIDATION_ERROR(HttpStatus.BAD_REQUEST, "Dữ liệu đầu vào không hợp lệ"),
    BAD_REQUEST(HttpStatus.BAD_REQUEST, "Yêu cầu không hợp lệ"),
    PASSWORD_ALREADY_SET(HttpStatus.BAD_REQUEST, "Tài khoản đã có mật khẩu, không thể thiết lập lại qua API này"),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "Chưa xác thực hoặc token không hợp lệ"),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "Email hoặc mật khẩu không chính xác"),
    INVALID_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED, "Refresh token không hợp lệ hoặc đã hết hạn"),
    INVALID_GOOGLE_TOKEN(HttpStatus.UNAUTHORIZED, "Google ID Token không hợp lệ hoặc đã hết hạn"),
    FORBIDDEN(HttpStatus.FORBIDDEN, "Bạn không có quyền thực hiện thao tác này"),
    ACCOUNT_LOCKED(HttpStatus.FORBIDDEN, "Tài khoản đang bị khóa hoặc vô hiệu hóa"),
    NOT_FOUND(HttpStatus.NOT_FOUND, "Không tìm thấy tài nguyên"),
    CONFLICT(HttpStatus.CONFLICT, "Xung đột dữ liệu"),
    EMAIL_ALREADY_EXISTS(HttpStatus.CONFLICT, "Email đã được sử dụng"),
    EMAIL_ALREADY_REGISTERED(HttpStatus.CONFLICT, "Email đã được đăng ký. Vui lòng đăng nhập và sử dụng chức năng liên kết Google."),
    GOOGLE_ACCOUNT_ALREADY_LINKED(HttpStatus.CONFLICT, "Tài khoản Google này đã được liên kết với người dùng khác"),
    GOOGLE_AUTH_NOT_CONFIGURED(HttpStatus.SERVICE_UNAVAILABLE, "Chưa cấu hình Google Client ID trên hệ thống"),
    STORAGE_NOT_CONFIGURED(HttpStatus.SERVICE_UNAVAILABLE, "Chưa cấu hình dịch vụ lưu trữ ảnh trên hệ thống"),
    STORAGE_ERROR(HttpStatus.BAD_GATEWAY, "Không thể xử lý lưu trữ ảnh, vui lòng thử lại"),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Đã xảy ra lỗi hệ thống");

    private final HttpStatus status;
    private final String defaultMessage;

    ErrorCode(HttpStatus status, String defaultMessage) {
        this.status = status;
        this.defaultMessage = defaultMessage;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getDefaultMessage() {
        return defaultMessage;
    }
}

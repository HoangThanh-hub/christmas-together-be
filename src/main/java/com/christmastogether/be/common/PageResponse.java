package com.christmastogether.be.common;

import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.Page;

/**
 * Cấu trúc phản hồi phân trang thống nhất cho các API danh sách.
 */
public record PageResponse<T>(
        List<T> items,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean hasNext
) {

    public static <E, T> PageResponse<T> from(Page<E> pageData, Function<E, T> mapper) {
        List<T> mapped = pageData.getContent().stream().map(mapper).toList();
        return new PageResponse<>(
                mapped,
                pageData.getNumber(),
                pageData.getSize(),
                pageData.getTotalElements(),
                pageData.getTotalPages(),
                pageData.hasNext()
        );
    }
}

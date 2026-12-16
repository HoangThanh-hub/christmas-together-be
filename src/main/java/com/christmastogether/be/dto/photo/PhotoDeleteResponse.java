package com.christmastogether.be.dto.photo;

public record PhotoDeleteResponse(
        Long deletedId,
        Long syncVersion
) {
}

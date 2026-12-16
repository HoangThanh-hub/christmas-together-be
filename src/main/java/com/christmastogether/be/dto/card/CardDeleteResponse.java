package com.christmastogether.be.dto.card;

public record CardDeleteResponse(
        Long deletedId,
        Long syncVersion
) {
}

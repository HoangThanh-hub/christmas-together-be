package com.christmastogether.be.dto.ornament;

public record OrnamentDeleteResponse(
        Long deletedId,
        Long syncVersion
) {
}

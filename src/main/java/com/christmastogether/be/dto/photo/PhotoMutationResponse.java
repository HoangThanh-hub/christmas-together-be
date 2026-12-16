package com.christmastogether.be.dto.photo;

public record PhotoMutationResponse(
        PhotoDto photo,
        Long syncVersion
) {
}

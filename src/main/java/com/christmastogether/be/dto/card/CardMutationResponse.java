package com.christmastogether.be.dto.card;

public record CardMutationResponse(
        CardDetailDto card,
        Long syncVersion
) {
}

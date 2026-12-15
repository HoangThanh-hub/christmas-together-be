package com.christmastogether.be.dto.tree;

import java.time.Instant;

public record TreeSyncStatusResponse(
        String code,
        Long syncVersion,
        Instant serverTimestamp
) {
}

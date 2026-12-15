package com.christmastogether.be.dto.tree;

import com.christmastogether.be.entity.SharedTree;

public record TreeInfoDto(
        Long id,
        String code,
        String name,
        String description,
        Long syncVersion
) {

    public static TreeInfoDto from(SharedTree tree) {
        return new TreeInfoDto(
                tree.getId(),
                tree.getCode(),
                tree.getName(),
                tree.getDescription(),
                tree.getSyncVersion()
        );
    }
}

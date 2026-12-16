package com.christmastogether.be.repository;

import com.christmastogether.be.entity.Photo;
import com.christmastogether.be.entity.PhotoUsageType;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PhotoRepository extends JpaRepository<Photo, Long> {

    @EntityGraph(attributePaths = {"user"})
    Page<Photo> findByTreeIdAndUsageTypeOrderByDisplayOrderAscCreatedAtDescIdDesc(
            Long treeId,
            PhotoUsageType usageType,
            Pageable pageable
    );

    @EntityGraph(attributePaths = {"user"})
    Optional<Photo> findWithUserById(Long id);

    @EntityGraph(attributePaths = {"user"})
    Page<Photo> findByUserIdOrderByCreatedAtDescIdDesc(Long userId, Pageable pageable);

    @EntityGraph(attributePaths = {"user"})
    Page<Photo> findByUserIdAndUsageTypeOrderByCreatedAtDescIdDesc(
            Long userId,
            PhotoUsageType usageType,
            Pageable pageable
    );

    Optional<Photo> findByIdAndUserId(Long id, Long userId);

    boolean existsByStorageKey(String storageKey);

    long countByTreeIdAndUsageType(Long treeId, PhotoUsageType usageType);
}

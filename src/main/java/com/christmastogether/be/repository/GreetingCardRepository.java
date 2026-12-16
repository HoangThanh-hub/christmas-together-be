package com.christmastogether.be.repository;

import com.christmastogether.be.entity.GreetingCard;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GreetingCardRepository extends JpaRepository<GreetingCard, Long> {

    @EntityGraph(attributePaths = {"user", "photo"})
    Page<GreetingCard> findByTreeIdOrderByCreatedAtDescIdDesc(Long treeId, Pageable pageable);

    @EntityGraph(attributePaths = {"user", "photo"})
    Optional<GreetingCard> findWithUserAndPhotoById(Long id);

    Optional<GreetingCard> findByIdAndUserId(Long id, Long userId);

    /**
     * Tìm thiệp đang gắn photoId để cập nhật photo = null và tăng sync_version khi xóa ảnh đính kèm.
     */
    Optional<GreetingCard> findByPhotoId(Long photoId);

    boolean existsByPhotoId(Long photoId);

    long countByTreeId(Long treeId);
}

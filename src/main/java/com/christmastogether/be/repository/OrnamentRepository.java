package com.christmastogether.be.repository;

import com.christmastogether.be.entity.Ornament;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrnamentRepository extends JpaRepository<Ornament, Long> {

    @EntityGraph(attributePaths = {"user"})
    Page<Ornament> findByTreeIdOrderByCreatedAtDescIdDesc(Long treeId, Pageable pageable);

    @EntityGraph(attributePaths = {"user", "tree"})
    Optional<Ornament> findWithUserById(Long id);

    Optional<Ornament> findByIdAndUserId(Long id, Long userId);

    long countByTreeId(Long treeId);
}

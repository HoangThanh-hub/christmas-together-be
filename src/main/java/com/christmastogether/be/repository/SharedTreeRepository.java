package com.christmastogether.be.repository;

import com.christmastogether.be.entity.SharedTree;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SharedTreeRepository extends JpaRepository<SharedTree, Long> {

    Optional<SharedTree> findByCode(String code);

    /**
     * Khóa bản ghi cây thông trong transaction khi cần tăng syncVersion tuần tự
     * để tránh xung đột khi nhiều người dùng cùng đặt đồ trang trí đồng thời.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM SharedTree t WHERE t.code = :code")
    Optional<SharedTree> findByCodeForUpdate(@Param("code") String code);
}

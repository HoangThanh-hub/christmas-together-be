package com.christmastogether.be.service;

import com.christmastogether.be.common.CoordinateValidator;
import com.christmastogether.be.common.PageResponse;
import com.christmastogether.be.dto.ornament.OrnamentDeleteResponse;
import com.christmastogether.be.dto.ornament.OrnamentMutationResponse;
import com.christmastogether.be.dto.ornament.OrnamentRequest;
import com.christmastogether.be.dto.tree.OrnamentSummaryDto;
import com.christmastogether.be.entity.DesignMode;
import com.christmastogether.be.entity.Ornament;
import com.christmastogether.be.entity.SharedTree;
import com.christmastogether.be.entity.User;
import com.christmastogether.be.entity.UserStatus;
import com.christmastogether.be.exception.BusinessException;
import com.christmastogether.be.exception.ErrorCode;
import com.christmastogether.be.repository.OrnamentRepository;
import com.christmastogether.be.repository.SharedTreeRepository;
import com.christmastogether.be.repository.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Xử lý nghiệp vụ CRUD quả châu trang trí trên cây thông chung MAIN_TREE.
 */
@Service
public class OrnamentService {

    private static final int MAX_PAGE_SIZE = 100;

    private final OrnamentRepository ornamentRepository;
    private final SharedTreeRepository sharedTreeRepository;
    private final UserRepository userRepository;
    private final TreeService treeService;

    public OrnamentService(
            OrnamentRepository ornamentRepository,
            SharedTreeRepository sharedTreeRepository,
            UserRepository userRepository,
            TreeService treeService
    ) {
        this.ornamentRepository = ornamentRepository;
        this.sharedTreeRepository = sharedTreeRepository;
        this.userRepository = userRepository;
        this.treeService = treeService;
    }

    @Transactional
    public OrnamentMutationResponse createOrnament(OrnamentRequest request, Long currentUserId) {
        validateDesignFields(request);
        CoordinateValidator.NormalizedCoordinates coords = validateAndNormalize(request);
        User user = requireActiveUser(currentUserId);

        // Khóa và tăng sync_version trên MAIN_TREE trước khi INSERT vào ornaments để tránh deadlock FK S-lock -> X-lock trên MySQL InnoDB.
        Long syncVersion = treeService.incrementSyncVersion("ORNAMENT_CREATED");
        SharedTree mainTree = requireActiveMainTree();

        Ornament ornament = new Ornament();
        ornament.setTree(mainTree);
        ornament.setUser(user);
        applyRequestFields(ornament, request, coords);

        Ornament saved = ornamentRepository.save(ornament);

        return new OrnamentMutationResponse(OrnamentSummaryDto.from(saved), syncVersion);
    }

    @Transactional(readOnly = true)
    public PageResponse<OrnamentSummaryDto> listOrnaments(int page, int size) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessException(
                    ErrorCode.BAD_REQUEST,
                    "Tham số phân trang không hợp lệ (page >= 0, 1 <= size <= 100)"
            );
        }

        SharedTree mainTree = requireActiveMainTree();
        Page<Ornament> ornamentPage = ornamentRepository.findByTreeIdOrderByCreatedAtDescIdDesc(
                mainTree.getId(),
                PageRequest.of(page, size)
        );
        return PageResponse.from(ornamentPage, OrnamentSummaryDto::from);
    }

    @Transactional
    public OrnamentMutationResponse updateOrnament(Long ornamentId, OrnamentRequest request, Long currentUserId) {
        validateDesignFields(request);
        CoordinateValidator.NormalizedCoordinates coords = validateAndNormalize(request);
        requireActiveUser(currentUserId);

        Ornament ornament = ornamentRepository.findWithUserById(ornamentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "Không tìm thấy quả châu"));

        if (!ornament.getUser().getId().equals(currentUserId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }

        // Giữ thứ tự khóa nhất quán: khóa MAIN_TREE trước khi ghi bảng ornaments.
        Long syncVersion = treeService.incrementSyncVersion("ORNAMENT_UPDATED");

        applyRequestFields(ornament, request, coords);
        Ornament updated = ornamentRepository.save(ornament);

        return new OrnamentMutationResponse(OrnamentSummaryDto.from(updated), syncVersion);
    }

    @Transactional
    public OrnamentDeleteResponse deleteOrnament(Long ornamentId, Long currentUserId) {
        requireActiveUser(currentUserId);

        Ornament ornament = ornamentRepository.findWithUserById(ornamentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "Không tìm thấy quả châu"));

        if (!ornament.getUser().getId().equals(currentUserId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }

        // Giữ thứ tự khóa nhất quán: khóa MAIN_TREE trước khi xóa khỏi bảng ornaments.
        Long syncVersion = treeService.incrementSyncVersion("ORNAMENT_DELETED");
        ornamentRepository.delete(ornament);

        return new OrnamentDeleteResponse(ornamentId, syncVersion);
    }

    private void validateDesignFields(OrnamentRequest request) {
        if (request.designMode() == DesignMode.PRESET
                && (request.presetCode() == null || request.presetCode().isBlank())) {
            throw new BusinessException(
                    ErrorCode.VALIDATION_ERROR,
                    "Mã mẫu (presetCode) là bắt buộc khi chọn chế độ PRESET"
            );
        }
    }

    private CoordinateValidator.NormalizedCoordinates validateAndNormalize(OrnamentRequest request) {
        return CoordinateValidator.validateAndNormalize(
                request.positionX(),
                request.positionY(),
                request.positionZ(),
                request.normalX(),
                request.normalY(),
                request.normalZ()
        );
    }

    private User requireActiveUser(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));

        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.ACCOUNT_LOCKED);
        }

        return user;
    }

    private SharedTree requireActiveMainTree() {
        return sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE)
                .filter(SharedTree::isActive)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "Không tìm thấy cây thông chung"));
    }

    private void applyRequestFields(
            Ornament ornament,
            OrnamentRequest request,
            CoordinateValidator.NormalizedCoordinates coords
    ) {
        ornament.setDesignMode(request.designMode());
        ornament.setPresetCode(trimToNull(request.presetCode()));
        ornament.setPrimaryColor(request.primaryColor().trim());
        ornament.setAccentColor(trimToNull(request.accentColor()));
        ornament.setPattern(trimToNull(request.pattern()));
        ornament.setMaterialType(request.materialType());
        ornament.setMessage(trimToNull(request.message()));
        ornament.setPositionX(coords.positionX());
        ornament.setPositionY(coords.positionY());
        ornament.setPositionZ(coords.positionZ());
        ornament.setNormalX(coords.normalX());
        ornament.setNormalY(coords.normalY());
        ornament.setNormalZ(coords.normalZ());
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}

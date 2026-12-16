package com.christmastogether.be.service;

import com.christmastogether.be.common.ImageValidator;
import com.christmastogether.be.common.PageResponse;
import com.christmastogether.be.dto.photo.PhotoDeleteResponse;
import com.christmastogether.be.dto.photo.PhotoDto;
import com.christmastogether.be.dto.photo.PhotoMutationResponse;
import com.christmastogether.be.dto.tree.GarlandPhotoDto;
import com.christmastogether.be.entity.Photo;
import com.christmastogether.be.entity.PhotoUsageType;
import com.christmastogether.be.entity.SharedTree;
import com.christmastogether.be.entity.User;
import com.christmastogether.be.entity.UserStatus;
import com.christmastogether.be.exception.BusinessException;
import com.christmastogether.be.exception.ErrorCode;
import com.christmastogether.be.repository.GreetingCardRepository;
import com.christmastogether.be.repository.PhotoRepository;
import com.christmastogether.be.repository.SharedTreeRepository;
import com.christmastogether.be.repository.UserRepository;
import com.christmastogether.be.service.storage.ObjectStorageService;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

/**
 * Xử lý nghiệp vụ upload, truy vấn và xóa ảnh (GARLAND & CARD_ATTACHMENT),
 * đảm bảo không giữ DB transaction trong lúc gọi mạng R2.
 */
@Service
public class PhotoService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_CAPTION_LENGTH = 300;
    private static final int R2_DELETE_RETRY_ATTEMPTS = 3;

    private final PhotoRepository photoRepository;
    private final GreetingCardRepository greetingCardRepository;
    private final SharedTreeRepository sharedTreeRepository;
    private final UserRepository userRepository;
    private final TreeService treeService;
    private final ObjectStorageService objectStorageService;
    private final TransactionTemplate writeTx;
    private final TransactionTemplate readTx;
    private final long maxFileSizeBytes;

    public PhotoService(
            PhotoRepository photoRepository,
            GreetingCardRepository greetingCardRepository,
            SharedTreeRepository sharedTreeRepository,
            UserRepository userRepository,
            TreeService treeService,
            ObjectStorageService objectStorageService,
            PlatformTransactionManager transactionManager,
            @Value("${app.photo.max-file-size-bytes:5242880}") long maxFileSizeBytes
    ) {
        this.photoRepository = photoRepository;
        this.greetingCardRepository = greetingCardRepository;
        this.sharedTreeRepository = sharedTreeRepository;
        this.userRepository = userRepository;
        this.treeService = treeService;
        this.objectStorageService = objectStorageService;
        this.writeTx = new TransactionTemplate(transactionManager);
        this.readTx = new TransactionTemplate(transactionManager);
        this.readTx.setReadOnly(true);
        this.maxFileSizeBytes = maxFileSizeBytes;
    }

    public PhotoMutationResponse uploadPhoto(
            MultipartFile file,
            PhotoUsageType usageType,
            String caption,
            Integer displayOrder,
            Long currentUserId
    ) {
        if (usageType == null) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Loại ảnh (usageType) không được để trống");
        }

        String normalizedCaption = normalizeCaption(caption);
        if (displayOrder != null && displayOrder < 0) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Thứ tự hiển thị không được âm");
        }

        ImageValidator.ValidatedImage validated = ImageValidator.validate(file, maxFileSizeBytes);

        // Kiểm tra trước tài khoản & MAIN_TREE (read-only) trước khi gọi mạng R2
        readTx.executeWithoutResult(status -> {
            requireActiveUser(currentUserId);
            requireActiveMainTree();
        });

        String storageKey = generateStorageKey(usageType, validated.extension());
        String publicUrl = objectStorageService.uploadObject(storageKey, validated.bytes(), validated.mimeType());

        try {
            return writeTx.execute(status -> {
                User user = requireActiveUser(currentUserId);
                Long syncVersion = null;
                if (usageType == PhotoUsageType.GARLAND) {
                    // Khóa MAIN_TREE trước khi lưu ảnh GARLAND (lock-before-write)
                    syncVersion = treeService.incrementSyncVersion("PHOTO_GARLAND_ADDED");
                }

                SharedTree mainTree = requireActiveMainTree();

                Photo photo = new Photo();
                photo.setTree(mainTree);
                photo.setUser(user);
                photo.setUsageType(usageType);
                photo.setImageUrl(publicUrl);
                photo.setStorageKey(storageKey);
                photo.setCaption(normalizedCaption);
                photo.setMimeType(validated.mimeType());
                photo.setFileSize(validated.fileSize());
                photo.setWidth(validated.width());
                photo.setHeight(validated.height());
                photo.setDisplayOrder(displayOrder);

                Photo saved = photoRepository.saveAndFlush(photo);
                return new PhotoMutationResponse(PhotoDto.from(saved), syncVersion);
            });
        } catch (RuntimeException ex) {
            // Compensation delete: DB rollback -> xóa object mồ côi trên R2
            objectStorageService.deleteObject(storageKey);
            throw ex;
        }
    }

    public PageResponse<GarlandPhotoDto> listGarlandPhotos(int page, int size) {
        validatePagination(page, size);
        return readTx.execute(status -> {
            SharedTree mainTree = requireActiveMainTree();
            Page<Photo> photoPage = photoRepository.findByTreeIdAndUsageTypeOrderByDisplayOrderAscCreatedAtDescIdDesc(
                    mainTree.getId(),
                    PhotoUsageType.GARLAND,
                    PageRequest.of(page, size)
            );
            return PageResponse.from(photoPage, GarlandPhotoDto::from);
        });
    }

    public PageResponse<PhotoDto> listMyPhotos(Long currentUserId, PhotoUsageType usageType, int page, int size) {
        validatePagination(page, size);
        return readTx.execute(status -> {
            requireActiveUserExists(currentUserId);
            PageRequest pageable = PageRequest.of(page, size);
            Page<Photo> photoPage = usageType == null
                    ? photoRepository.findByUserIdOrderByCreatedAtDescIdDesc(currentUserId, pageable)
                    : photoRepository.findByUserIdAndUsageTypeOrderByCreatedAtDescIdDesc(currentUserId, usageType, pageable);
            return PageResponse.from(photoPage, PhotoDto::from);
        });
    }

    public PhotoDeleteResponse deletePhoto(Long photoId, Long currentUserId) {
        DeleteTxResult txResult = writeTx.execute(status -> {
            requireActiveUser(currentUserId);

            Photo photo = photoRepository.findWithUserById(photoId)
                    .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "Không tìm thấy ảnh"));

            if (!photo.getUser().getId().equals(currentUserId)) {
                throw new BusinessException(ErrorCode.FORBIDDEN);
            }

            String storageKey = photo.getStorageKey();
            Long syncVersion = null;

            if (photo.getUsageType() == PhotoUsageType.GARLAND) {
                syncVersion = treeService.incrementSyncVersion("PHOTO_GARLAND_DELETED");
                photoRepository.delete(photo);
            } else {
                var linkedCardOpt = greetingCardRepository.findByPhotoId(photoId);
                if (linkedCardOpt.isPresent()) {
                    var linkedCard = linkedCardOpt.get();
                    syncVersion = treeService.incrementSyncVersion("CARD_UPDATED");
                    linkedCard.setPhoto(null);
                    greetingCardRepository.saveAndFlush(linkedCard);
                }
                photoRepository.delete(photo);
            }

            return new DeleteTxResult(photoId, storageKey, syncVersion);
        });

        if (txResult != null) {
            // Chỉ xóa trên R2 sau khi DB transaction đã commit thành công
            objectStorageService.deleteObjectWithRetry(txResult.storageKey(), R2_DELETE_RETRY_ATTEMPTS);
            return new PhotoDeleteResponse(txResult.deletedId(), txResult.syncVersion());
        }

        throw new IllegalStateException("Không thể xóa ảnh");
    }

    private void validatePagination(int page, int size) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessException(
                    ErrorCode.BAD_REQUEST,
                    "Tham số phân trang không hợp lệ (page >= 0, 1 <= size <= 100)"
            );
        }
    }

    private String normalizeCaption(String caption) {
        if (caption == null) {
            return null;
        }
        String trimmed = caption.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > MAX_CAPTION_LENGTH) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Chú thích ảnh tối đa 300 ký tự");
        }
        return trimmed;
    }

    private String generateStorageKey(PhotoUsageType usageType, String extension) {
        ZonedDateTime now = ZonedDateTime.now(ZoneOffset.UTC);
        return String.format(
                "photos/%s/%d/%02d/%s.%s",
                usageType.name().toLowerCase(Locale.ROOT),
                now.getYear(),
                now.getMonthValue(),
                UUID.randomUUID(),
                extension
        );
    }

    private User requireActiveUser(Long userId) {
        User user = requireActiveUserExists(userId);
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.ACCOUNT_LOCKED);
        }
        return user;
    }

    private User requireActiveUserExists(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
    }

    private SharedTree requireActiveMainTree() {
        return sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE)
                .filter(SharedTree::isActive)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "Không tìm thấy cây thông chung"));
    }

    private record DeleteTxResult(Long deletedId, String storageKey, Long syncVersion) {
    }
}

package com.christmastogether.be.service;

import com.christmastogether.be.common.CoordinateValidator;
import com.christmastogether.be.common.PageResponse;
import com.christmastogether.be.dto.card.CardDeleteResponse;
import com.christmastogether.be.dto.card.CardDetailDto;
import com.christmastogether.be.dto.card.CardMutationResponse;
import com.christmastogether.be.dto.card.CardRequest;
import com.christmastogether.be.dto.tree.CardSummaryDto;
import com.christmastogether.be.entity.GreetingCard;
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
import java.util.Locale;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Xử lý nghiệp vụ CRUD thiệp chúc mừng Giáng sinh trên cây thông chung MAIN_TREE.
 */
@Service
public class GreetingCardService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final String UK_CARD_PHOTO = "uk_greeting_cards_photo";

    private final GreetingCardRepository greetingCardRepository;
    private final PhotoRepository photoRepository;
    private final SharedTreeRepository sharedTreeRepository;
    private final UserRepository userRepository;
    private final TreeService treeService;

    public GreetingCardService(
            GreetingCardRepository greetingCardRepository,
            PhotoRepository photoRepository,
            SharedTreeRepository sharedTreeRepository,
            UserRepository userRepository,
            TreeService treeService
    ) {
        this.greetingCardRepository = greetingCardRepository;
        this.photoRepository = photoRepository;
        this.sharedTreeRepository = sharedTreeRepository;
        this.userRepository = userRepository;
        this.treeService = treeService;
    }

    @Transactional
    public CardMutationResponse createCard(CardRequest request, Long currentUserId) {
        CoordinateValidator.NormalizedCoordinates coords = validateAndNormalize(request);
        User user = requireActiveUser(currentUserId);
        Photo attachedPhoto = resolveOptionalPhoto(request.photoId(), currentUserId, null);

        // Khóa và tăng sync_version trên MAIN_TREE trước khi tải SharedTree/INSERT vào greeting_cards
        // để tránh Hibernate L1 cache giữ snapshot cũ và tránh deadlock InnoDB.
        Long syncVersion = treeService.incrementSyncVersion("CARD_CREATED");
        SharedTree mainTree = requireActiveMainTree();

        if (attachedPhoto != null && !attachedPhoto.getTree().getId().equals(mainTree.getId())) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Ảnh không thuộc cây thông chung");
        }

        GreetingCard card = new GreetingCard();
        card.setTree(mainTree);
        card.setUser(user);
        applyRequestFields(card, request, attachedPhoto, coords);

        GreetingCard saved = saveCardHandlingPhotoUnique(card);
        return new CardMutationResponse(CardDetailDto.from(saved), syncVersion);
    }

    @Transactional(readOnly = true)
    public PageResponse<CardSummaryDto> listCards(int page, int size) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessException(
                    ErrorCode.BAD_REQUEST,
                    "Tham số phân trang không hợp lệ (page >= 0, 1 <= size <= 100)"
            );
        }

        SharedTree mainTree = requireActiveMainTree();
        Page<GreetingCard> cardPage = greetingCardRepository.findByTreeIdOrderByCreatedAtDescIdDesc(
                mainTree.getId(),
                PageRequest.of(page, size)
        );
        return PageResponse.from(cardPage, CardSummaryDto::from);
    }

    @Transactional(readOnly = true)
    public CardDetailDto getCardDetail(Long cardId) {
        GreetingCard card = greetingCardRepository.findWithUserAndPhotoById(cardId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "Không tìm thấy thiệp"));
        return CardDetailDto.from(card);
    }

    @Transactional
    public CardMutationResponse updateCard(Long cardId, CardRequest request, Long currentUserId) {
        CoordinateValidator.NormalizedCoordinates coords = validateAndNormalize(request);
        requireActiveUser(currentUserId);

        GreetingCard card = greetingCardRepository.findWithUserAndPhotoById(cardId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "Không tìm thấy thiệp"));

        if (!card.getUser().getId().equals(currentUserId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }

        Photo attachedPhoto = resolveOptionalPhoto(
                request.photoId(),
                currentUserId,
                card.getId()
        );
        if (attachedPhoto != null && !attachedPhoto.getTree().getId().equals(card.getTree().getId())) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Ảnh không thuộc cây thông chung");
        }

        // Khóa MAIN_TREE trước khi ghi bảng greeting_cards để giữ lock ordering nhất quán.
        Long syncVersion = treeService.incrementSyncVersion("CARD_UPDATED");

        applyRequestFields(card, request, attachedPhoto, coords);
        GreetingCard updated = saveCardHandlingPhotoUnique(card);

        return new CardMutationResponse(CardDetailDto.from(updated), syncVersion);
    }

    @Transactional
    public CardDeleteResponse deleteCard(Long cardId, Long currentUserId) {
        requireActiveUser(currentUserId);

        GreetingCard card = greetingCardRepository.findWithUserAndPhotoById(cardId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "Không tìm thấy thiệp"));

        if (!card.getUser().getId().equals(currentUserId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }

        // Khóa MAIN_TREE trước khi xóa khỏi bảng greeting_cards để giữ lock ordering nhất quán.
        Long syncVersion = treeService.incrementSyncVersion("CARD_DELETED");
        greetingCardRepository.delete(card);

        return new CardDeleteResponse(cardId, syncVersion);
    }

    private Photo resolveOptionalPhoto(Long photoId, Long currentUserId, Long currentCardId) {
        if (photoId == null) {
            return null;
        }

        Photo photo = photoRepository.findById(photoId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "Không tìm thấy ảnh đính kèm"));

        if (!photo.getUser().getId().equals(currentUserId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "Bạn không có quyền sử dụng ảnh của người khác");
        }

        if (photo.getUsageType() != PhotoUsageType.CARD_ATTACHMENT) {
            throw new BusinessException(
                    ErrorCode.VALIDATION_ERROR,
                    "Chỉ có thể đính kèm ảnh thuộc loại CARD_ATTACHMENT"
            );
        }

        greetingCardRepository.findByPhotoId(photoId).ifPresent(existingCard -> {
            if (currentCardId == null || !existingCard.getId().equals(currentCardId)) {
                throw new BusinessException(ErrorCode.CONFLICT, "Ảnh này đã được đính kèm vào một thiệp khác");
            }
        });

        return photo;
    }

    private GreetingCard saveCardHandlingPhotoUnique(GreetingCard card) {
        try {
            return greetingCardRepository.saveAndFlush(card);
        } catch (DataIntegrityViolationException ex) {
            if (isPhotoUniqueConstraintViolation(ex)) {
                throw new BusinessException(ErrorCode.CONFLICT, "Ảnh này đã được đính kèm vào một thiệp khác");
            }
            throw ex;
        }
    }

    private boolean isPhotoUniqueConstraintViolation(Throwable ex) {
        Throwable current = ex;
        while (current != null) {
            if (current instanceof ConstraintViolationException cve) {
                String constraintName = cve.getConstraintName();
                if (constraintName != null
                        && constraintName.toLowerCase(Locale.ROOT).contains(UK_CARD_PHOTO)) {
                    return true;
                }
            }
            String message = current.getMessage();
            if (message != null && message.toLowerCase(Locale.ROOT).contains(UK_CARD_PHOTO)) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private CoordinateValidator.NormalizedCoordinates validateAndNormalize(CardRequest request) {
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
            GreetingCard card,
            CardRequest request,
            Photo attachedPhoto,
            CoordinateValidator.NormalizedCoordinates coords
    ) {
        card.setTemplateCode(request.templateCode().trim());
        card.setTitle(normalizeOptionalText(request.title()));
        card.setContent(request.content().trim());
        card.setSenderName(normalizeOptionalText(request.senderName()));
        card.setPhoto(attachedPhoto);
        card.setPositionX(coords.positionX());
        card.setPositionY(coords.positionY());
        card.setPositionZ(coords.positionZ());
        card.setNormalX(coords.normalX());
        card.setNormalY(coords.normalY());
        card.setNormalZ(coords.normalZ());
    }

    private String normalizeOptionalText(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}

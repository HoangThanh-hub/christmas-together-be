package com.christmastogether.be.service;

import com.christmastogether.be.dto.tree.CardSummaryDto;
import com.christmastogether.be.dto.tree.GarlandPhotoDto;
import com.christmastogether.be.dto.tree.OrnamentSummaryDto;
import com.christmastogether.be.dto.tree.TreeInfoDto;
import com.christmastogether.be.dto.tree.TreeResponse;
import com.christmastogether.be.dto.tree.TreeSyncStatusResponse;
import com.christmastogether.be.entity.GreetingCard;
import com.christmastogether.be.entity.Ornament;
import com.christmastogether.be.entity.Photo;
import com.christmastogether.be.entity.PhotoUsageType;
import com.christmastogether.be.entity.SharedTree;
import com.christmastogether.be.event.TreeUpdatedEvent;
import com.christmastogether.be.exception.BusinessException;
import com.christmastogether.be.exception.ErrorCode;
import com.christmastogether.be.repository.GreetingCardRepository;
import com.christmastogether.be.repository.OrnamentRepository;
import com.christmastogether.be.repository.PhotoRepository;
import com.christmastogether.be.repository.SharedTreeRepository;
import java.time.Instant;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class TreeService {

    public static final String MAIN_TREE_CODE = "MAIN_TREE";
    private static final int ORNAMENTS_LIMIT = 200;
    private static final int CARDS_LIMIT = 100;
    private static final int GARLAND_PHOTOS_LIMIT = 50;

    private final SharedTreeRepository sharedTreeRepository;
    private final OrnamentRepository ornamentRepository;
    private final GreetingCardRepository greetingCardRepository;
    private final PhotoRepository photoRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final TransactionOperations writeNewTx;
    private final TransactionOperations readNewTx;

    @Autowired
    public TreeService(
            SharedTreeRepository sharedTreeRepository,
            OrnamentRepository ornamentRepository,
            GreetingCardRepository greetingCardRepository,
            PhotoRepository photoRepository,
            ApplicationEventPublisher eventPublisher,
            PlatformTransactionManager transactionManager
    ) {
        this(
                sharedTreeRepository,
                ornamentRepository,
                greetingCardRepository,
                photoRepository,
                eventPublisher,
                createWriteNewTxTemplate(transactionManager),
                createReadNewTxTemplate(transactionManager)
        );
    }

    TreeService(
            SharedTreeRepository sharedTreeRepository,
            OrnamentRepository ornamentRepository,
            GreetingCardRepository greetingCardRepository,
            PhotoRepository photoRepository,
            ApplicationEventPublisher eventPublisher,
            TransactionOperations writeNewTx,
            TransactionOperations readNewTx
    ) {
        this.sharedTreeRepository = sharedTreeRepository;
        this.ornamentRepository = ornamentRepository;
        this.greetingCardRepository = greetingCardRepository;
        this.photoRepository = photoRepository;
        this.eventPublisher = eventPublisher;
        this.writeNewTx = writeNewTx;
        this.readNewTx = readNewTx;
    }

    @Transactional(readOnly = true)
    public TreeResponse getTree() {
        SharedTree tree = findActiveMainTree();

        Page<Ornament> ornamentPage = ornamentRepository.findByTreeIdOrderByCreatedAtDescIdDesc(
                tree.getId(), PageRequest.of(0, ORNAMENTS_LIMIT)
        );
        Page<GreetingCard> cardPage = greetingCardRepository.findByTreeIdOrderByCreatedAtDescIdDesc(
                tree.getId(), PageRequest.of(0, CARDS_LIMIT)
        );
        Page<Photo> photoPage = photoRepository.findByTreeIdAndUsageTypeOrderByDisplayOrderAscCreatedAtDescIdDesc(
                tree.getId(), PhotoUsageType.GARLAND, PageRequest.of(0, GARLAND_PHOTOS_LIMIT)
        );

        return new TreeResponse(
                TreeInfoDto.from(tree),
                ornamentPage.getContent().stream().map(OrnamentSummaryDto::from).toList(),
                ornamentPage.hasNext(),
                cardPage.getContent().stream().map(CardSummaryDto::from).toList(),
                cardPage.hasNext(),
                photoPage.getContent().stream().map(GarlandPhotoDto::from).toList(),
                photoPage.hasNext()
        );
    }

    @Transactional(readOnly = true)
    public TreeSyncStatusResponse getSyncStatus() {
        SharedTree tree = findActiveMainTree();
        return new TreeSyncStatusResponse(tree.getCode(), tree.getSyncVersion(), Instant.now());
    }

    /**
     * Khởi tạo bản ghi MAIN_TREE nếu chưa tồn tại.
     * Không giữ @Transactional bao trùm để tránh dùng lại Session lỗi hoặc snapshot REPEATABLE_READ cũ
     * khi một instance khác vừa commit MAIN_TREE đồng thời.
     */
    public SharedTree ensureMainTreeExists() {
        Optional<SharedTree> existing = readNewTx.execute(status ->
                sharedTreeRepository.findByCode(MAIN_TREE_CODE));
        if (existing != null && existing.isPresent()) {
            return existing.get();
        }

        try {
            return writeNewTx.execute(status -> {
                SharedTree mainTree = new SharedTree();
                mainTree.setCode(MAIN_TREE_CODE);
                mainTree.setName("Christmas Together Community Tree");
                mainTree.setDescription("Cây thông Giáng sinh cộng đồng duy nhất của Christmas Together.");
                mainTree.setSyncVersion(0L);
                mainTree.setActive(true);
                return sharedTreeRepository.saveAndFlush(mainTree);
            });
        } catch (DataIntegrityViolationException ex) {
            // Transaction ghi đã rollback hoàn toàn; đọc lại trong một transaction/snapshot mới.
            Optional<SharedTree> fallback = readNewTx.execute(status ->
                    sharedTreeRepository.findByCode(MAIN_TREE_CODE));
            if (fallback != null && fallback.isPresent()) {
                return fallback.get();
            }
            throw new IllegalStateException("Không thể khởi tạo hoặc đọc MAIN_TREE sau lỗi ràng buộc dữ liệu", ex);
        }
    }

    /**
     * Tăng sync_version một cách nguyên tử bằng khóa PESSIMISTIC_WRITE trong transaction
     * và phát TreeUpdatedEvent để các listener AFTER_COMMIT xử lý realtime sau này.
     */
    @Transactional
    public Long incrementSyncVersion(String changeType) {
        SharedTree tree = sharedTreeRepository.findByCodeForUpdate(MAIN_TREE_CODE)
                .filter(SharedTree::isActive)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "Không tìm thấy cây thông chung"));

        long updatedVersion = tree.getSyncVersion() + 1L;
        tree.setSyncVersion(updatedVersion);
        sharedTreeRepository.save(tree);

        eventPublisher.publishEvent(new TreeUpdatedEvent(
                tree.getCode(),
                updatedVersion,
                changeType,
                Instant.now()
        ));

        return updatedVersion;
    }

    private SharedTree findActiveMainTree() {
        return sharedTreeRepository.findByCode(MAIN_TREE_CODE)
                .filter(SharedTree::isActive)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "Không tìm thấy cây thông chung"));
    }

    private static TransactionTemplate createWriteNewTxTemplate(PlatformTransactionManager tm) {
        TransactionTemplate template = new TransactionTemplate(tm);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template;
    }

    private static TransactionTemplate createReadNewTxTemplate(PlatformTransactionManager tm) {
        TransactionTemplate template = new TransactionTemplate(tm);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        template.setReadOnly(true);
        return template;
    }
}

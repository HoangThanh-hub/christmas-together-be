package com.christmastogether.be.service;

import com.christmastogether.be.common.PageResponse;
import com.christmastogether.be.dto.ornament.OrnamentDeleteResponse;
import com.christmastogether.be.dto.ornament.OrnamentMutationResponse;
import com.christmastogether.be.dto.ornament.OrnamentRequest;
import com.christmastogether.be.dto.tree.OrnamentSummaryDto;
import com.christmastogether.be.entity.DesignMode;
import com.christmastogether.be.entity.MaterialType;
import com.christmastogether.be.entity.Ornament;
import com.christmastogether.be.entity.SharedTree;
import com.christmastogether.be.entity.User;
import com.christmastogether.be.entity.UserRole;
import com.christmastogether.be.entity.UserStatus;
import com.christmastogether.be.exception.BusinessException;
import com.christmastogether.be.exception.ErrorCode;
import com.christmastogether.be.repository.OrnamentRepository;
import com.christmastogether.be.repository.SharedTreeRepository;
import com.christmastogether.be.repository.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrnamentServiceTest {

    @Mock
    private OrnamentRepository ornamentRepository;

    @Mock
    private SharedTreeRepository sharedTreeRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private TreeService treeService;

    @InjectMocks
    private OrnamentService ornamentService;

    private User activeUser;
    private User otherUser;
    private SharedTree mainTree;

    @BeforeEach
    void setUp() {
        activeUser = createUser(1L, "user1@example.com", "Thanh", UserStatus.ACTIVE);
        otherUser = createUser(2L, "user2@example.com", "Other", UserStatus.ACTIVE);

        mainTree = new SharedTree();
        ReflectionTestUtils.setField(mainTree, "id", 10L);
        mainTree.setCode(TreeService.MAIN_TREE_CODE);
        mainTree.setName("Christmas Together Community Tree");
        mainTree.setActive(true);
        mainTree.setSyncVersion(1L);
    }

    @Test
    void createOrnamentShouldSaveNormalizedCoordinatesAndIncrementSyncVersionOnce() {
        OrnamentRequest request = new OrnamentRequest(
                DesignMode.CUSTOM, null, "#d4af37", "#ffffff", "SNOWFLAKE",
                MaterialType.METALLIC, "Giáng sinh an lành",
                1.0, 2.5, -1.0,
                3.0, 0.0, 4.0
        );
        when(userRepository.findById(1L)).thenReturn(Optional.of(activeUser));
        when(sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE)).thenReturn(Optional.of(mainTree));
        when(ornamentRepository.save(any(Ornament.class))).thenAnswer(invocation -> {
            Ornament entity = invocation.getArgument(0);
            ReflectionTestUtils.setField(entity, "id", 100L);
            ReflectionTestUtils.setField(entity, "createdAt", Instant.now());
            return entity;
        });
        when(treeService.incrementSyncVersion("ORNAMENT_CREATED")).thenReturn(2L);

        OrnamentMutationResponse response = ornamentService.createOrnament(request, 1L);

        assertEquals(100L, response.ornament().id());
        assertEquals(2L, response.syncVersion());
        assertEquals(0.6, response.ornament().coordinates().normalX(), 1e-6);
        assertEquals(0.0, response.ornament().coordinates().normalY(), 1e-6);
        assertEquals(0.8, response.ornament().coordinates().normalZ(), 1e-6);
        assertEquals("Thanh", response.ornament().owner().displayName());

        ArgumentCaptor<Ornament> captor = ArgumentCaptor.forClass(Ornament.class);
        InOrder order = inOrder(treeService, ornamentRepository);
        order.verify(treeService, times(1)).incrementSyncVersion("ORNAMENT_CREATED");
        order.verify(ornamentRepository).save(captor.capture());
        assertEquals(mainTree, captor.getValue().getTree());
        assertEquals(activeUser, captor.getValue().getUser());
    }

    @Test
    void createOrnamentShouldRejectPresetWithoutPresetCodeAndNotIncrementSyncVersion() {
        OrnamentRequest request = new OrnamentRequest(
                DesignMode.PRESET, "  ", "#b91c1c", null, null,
                MaterialType.GLASS, null,
                0.5, 1.5, 0.5,
                0.0, 0.0, 1.0
        );

        BusinessException ex = assertThrows(BusinessException.class, () ->
                ornamentService.createOrnament(request, 1L));

        assertEquals(ErrorCode.VALIDATION_ERROR, ex.getErrorCode());
        verify(ornamentRepository, never()).save(any());
        verify(treeService, never()).incrementSyncVersion(anyString());
    }

    @Test
    void createOrnamentShouldRejectLockedOrDisabledUserAndNotIncrementSyncVersion() {
        User lockedUser = createUser(3L, "locked@example.com", "Locked", UserStatus.LOCKED);
        OrnamentRequest request = validCustomRequest();
        when(userRepository.findById(3L)).thenReturn(Optional.of(lockedUser));

        BusinessException lockedEx = assertThrows(BusinessException.class, () ->
                ornamentService.createOrnament(request, 3L));
        assertEquals(ErrorCode.ACCOUNT_LOCKED, lockedEx.getErrorCode());

        User disabledUser = createUser(4L, "disabled@example.com", "Disabled", UserStatus.DISABLED);
        when(userRepository.findById(4L)).thenReturn(Optional.of(disabledUser));

        BusinessException disabledEx = assertThrows(BusinessException.class, () ->
                ornamentService.createOrnament(request, 4L));
        assertEquals(ErrorCode.ACCOUNT_LOCKED, disabledEx.getErrorCode());

        verify(ornamentRepository, never()).save(any());
        verify(treeService, never()).incrementSyncVersion(anyString());
    }

    @Test
    void listOrnamentsShouldReturnPagedResultWithoutIncrementingSyncVersion() {
        Ornament ornament = createOrnamentEntity(11L, activeUser);
        PageRequest pageable = PageRequest.of(0, 20);
        when(sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE)).thenReturn(Optional.of(mainTree));
        when(ornamentRepository.findByTreeIdOrderByCreatedAtDescIdDesc(10L, pageable))
                .thenReturn(new PageImpl<>(List.of(ornament), pageable, 1));

        PageResponse<OrnamentSummaryDto> page = ornamentService.listOrnaments(0, 20);

        assertEquals(1, page.items().size());
        assertEquals(0, page.page());
        assertEquals(20, page.size());
        assertEquals(1L, page.totalElements());
        assertEquals(1, page.totalPages());
        assertFalse(page.hasNext());
        verify(treeService, never()).incrementSyncVersion(anyString());
    }

    @Test
    void listOrnamentsShouldRejectInvalidPaginationParams() {
        BusinessException negativePage = assertThrows(BusinessException.class, () ->
                ornamentService.listOrnaments(-1, 20));
        assertEquals(ErrorCode.BAD_REQUEST, negativePage.getErrorCode());

        BusinessException zeroSize = assertThrows(BusinessException.class, () ->
                ornamentService.listOrnaments(0, 0));
        assertEquals(ErrorCode.BAD_REQUEST, zeroSize.getErrorCode());

        BusinessException oversized = assertThrows(BusinessException.class, () ->
                ornamentService.listOrnaments(0, 101));
        assertEquals(ErrorCode.BAD_REQUEST, oversized.getErrorCode());
    }

    @Test
    void updateOrnamentShouldUpdateOwnOrnamentAndIncrementSyncVersionOnce() {
        Ornament existing = createOrnamentEntity(55L, activeUser);
        OrnamentRequest updateRequest = new OrnamentRequest(
                DesignMode.PRESET, "STAR_GOLD", "#ffd700", "#b91c1c", "STRIPE",
                MaterialType.GLOSSY, "Updated wish",
                0.8, 3.0, 0.2,
                0.0, 3.0, 4.0
        );
        when(userRepository.findById(1L)).thenReturn(Optional.of(activeUser));
        when(ornamentRepository.findWithUserById(55L)).thenReturn(Optional.of(existing));
        when(ornamentRepository.save(any(Ornament.class))).thenAnswer(inv -> inv.getArgument(0));
        when(treeService.incrementSyncVersion("ORNAMENT_UPDATED")).thenReturn(9L);

        OrnamentMutationResponse response = ornamentService.updateOrnament(55L, updateRequest, 1L);

        assertEquals(55L, response.ornament().id());
        assertEquals("STAR_GOLD", response.ornament().presetCode());
        assertEquals(MaterialType.GLOSSY, response.ornament().materialType());
        assertEquals(9L, response.syncVersion());
        assertEquals(0.6, response.ornament().coordinates().normalY(), 1e-6);
        assertEquals(0.8, response.ornament().coordinates().normalZ(), 1e-6);
        verify(treeService, times(1)).incrementSyncVersion("ORNAMENT_UPDATED");
    }

    @Test
    void updateOrnamentShouldForbidOtherOwnerAndNotIncrementSyncVersion() {
        Ornament existing = createOrnamentEntity(55L, otherUser);
        when(userRepository.findById(1L)).thenReturn(Optional.of(activeUser));
        when(ornamentRepository.findWithUserById(55L)).thenReturn(Optional.of(existing));

        BusinessException ex = assertThrows(BusinessException.class, () ->
                ornamentService.updateOrnament(55L, validCustomRequest(), 1L));

        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
        verify(ornamentRepository, never()).save(any());
        verify(treeService, never()).incrementSyncVersion(anyString());
    }

    @Test
    void updateOrnamentShouldThrowNotFoundWhenMissing() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(activeUser));
        when(ornamentRepository.findWithUserById(999L)).thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class, () ->
                ornamentService.updateOrnament(999L, validCustomRequest(), 1L));

        assertEquals(ErrorCode.NOT_FOUND, ex.getErrorCode());
        verify(treeService, never()).incrementSyncVersion(anyString());
    }

    @Test
    void deleteOrnamentShouldDeleteOwnOrnamentAndIncrementSyncVersionOnce() {
        Ornament existing = createOrnamentEntity(77L, activeUser);
        when(userRepository.findById(1L)).thenReturn(Optional.of(activeUser));
        when(ornamentRepository.findWithUserById(77L)).thenReturn(Optional.of(existing));
        when(treeService.incrementSyncVersion("ORNAMENT_DELETED")).thenReturn(12L);

        OrnamentDeleteResponse response = ornamentService.deleteOrnament(77L, 1L);

        assertEquals(77L, response.deletedId());
        assertEquals(12L, response.syncVersion());
        verify(ornamentRepository).delete(existing);
        verify(treeService, times(1)).incrementSyncVersion("ORNAMENT_DELETED");
    }

    @Test
    void deleteOrnamentShouldForbidOtherOwnerAndNotIncrementSyncVersion() {
        Ornament existing = createOrnamentEntity(77L, otherUser);
        when(userRepository.findById(1L)).thenReturn(Optional.of(activeUser));
        when(ornamentRepository.findWithUserById(77L)).thenReturn(Optional.of(existing));

        BusinessException ex = assertThrows(BusinessException.class, () ->
                ornamentService.deleteOrnament(77L, 1L));

        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
        verify(ornamentRepository, never()).delete(any());
        verify(treeService, never()).incrementSyncVersion(anyString());
    }

    @Test
    void deleteOrnamentShouldThrowNotFoundWhenMissing() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(activeUser));
        when(ornamentRepository.findWithUserById(888L)).thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class, () ->
                ornamentService.deleteOrnament(888L, 1L));

        assertEquals(ErrorCode.NOT_FOUND, ex.getErrorCode());
        verify(treeService, never()).incrementSyncVersion(anyString());
    }

    private OrnamentRequest validCustomRequest() {
        return new OrnamentRequest(
                DesignMode.CUSTOM, null, "#b91c1c", "#d4af37", null,
                MaterialType.GLASS, "Merry Christmas",
                0.5, 2.0, 0.5,
                0.0, 0.0, 1.0
        );
    }

    private User createUser(Long id, String email, String displayName, UserStatus status) {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", id);
        user.setEmail(email);
        user.setDisplayName(displayName);
        user.setStatus(status);
        user.setRole(UserRole.USER);
        return user;
    }

    private Ornament createOrnamentEntity(Long id, User owner) {
        Ornament ornament = new Ornament();
        ReflectionTestUtils.setField(ornament, "id", id);
        ReflectionTestUtils.setField(ornament, "createdAt", Instant.now());
        ornament.setTree(mainTree);
        ornament.setUser(owner);
        ornament.setDesignMode(DesignMode.PRESET);
        ornament.setPresetCode("CLASSIC_RED");
        ornament.setPrimaryColor("#b91c1c");
        ornament.setMaterialType(MaterialType.GLASS);
        ornament.setPositionX(0.5);
        ornament.setPositionY(2.0);
        ornament.setPositionZ(0.5);
        ornament.setNormalX(0.0);
        ornament.setNormalY(0.0);
        ornament.setNormalZ(1.0);
        return ornament;
    }
}

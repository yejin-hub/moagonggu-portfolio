package com.moagonggu.backend.groupbuy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.moagonggu.backend.domain.GroupBuy;
import com.moagonggu.backend.domain.User;
import com.moagonggu.backend.domain.enums.GroupBuyProgressStatus;
import com.moagonggu.backend.domain.enums.GroupBuyStatus;
import com.moagonggu.backend.domain.enums.GroupBuyType;
import com.moagonggu.backend.repository.CategoryRepository;
import com.moagonggu.backend.repository.GroupBuyOrderRepository;
import com.moagonggu.backend.repository.GroupBuyRepository;
import com.moagonggu.backend.repository.ProductRepository;
import com.moagonggu.backend.repository.UserRepository;
import com.moagonggu.backend.storage.ImageService;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.util.ReflectionTestUtils;

class GroupBuyCatalogServiceTests {
    private final GroupBuyRepository groups = mock(GroupBuyRepository.class);
    private final RecruitmentState recruitment = mock(RecruitmentState.class);
    private final GroupBuyService service = new GroupBuyService(groups, mock(GroupBuyOrderRepository.class),
        mock(ProductRepository.class), mock(CurrentUserResolver.class), mock(UserRepository.class),
        mock(ImageService.class), mock(CategoryRepository.class), recruitment);

    @Test
    void completedFilterReturnsOnlyGroupsWhoseComputedProgressIsCompleted() {
        GroupBuy completed = group("Completed");
        GroupBuy inProgress = group("In progress");
        GroupBuy cancelled = group("Cancelled");
        when(groups.findAll(any(Specification.class), any(Sort.class)))
            .thenReturn(List.of(completed, inProgress, cancelled));
        when(recruitment.inspect(completed)).thenReturn(snapshot(GroupBuyProgressStatus.COMPLETED));
        when(recruitment.inspect(inProgress)).thenReturn(snapshot(GroupBuyProgressStatus.IN_PROGRESS));
        when(recruitment.inspect(cancelled)).thenReturn(snapshot(GroupBuyProgressStatus.CANCELLED));

        var result = service.list(0, 12, null, null, "", null, GroupBuyProgressStatus.COMPLETED);

        assertEquals(List.of(completed.getId()), result.content().stream().map(GroupBuyDtos.Summary::id).toList());
        assertEquals(1, result.totalElements());
        verify(recruitment).inspect(completed);
        verify(recruitment).inspect(inProgress);
        verify(recruitment).inspect(cancelled);
    }

    private static GroupBuy group(String title) {
        GroupBuy group = new GroupBuy(title, null, mock(User.class), GroupBuyStatus.RECRUITING,
            Instant.now().minusSeconds(60), Instant.now().plusSeconds(3600), GroupBuyType.ORDER);
        ReflectionTestUtils.setField(group, "id", UUID.randomUUID());
        return group;
    }

    private static RecruitmentState.Snapshot snapshot(GroupBuyProgressStatus progress) {
        return new RecruitmentState.Snapshot(progress, Map.of(), 0);
    }
}

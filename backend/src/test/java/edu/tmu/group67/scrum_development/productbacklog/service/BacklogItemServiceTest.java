package edu.tmu.group67.scrum_development.productbacklog.service;

import edu.tmu.group67.scrum_development.enums.Status;
import edu.tmu.group67.scrum_development.productbacklog.model.entity.BacklogItemEntity;
import edu.tmu.group67.scrum_development.productbacklog.repository.BacklogItemRepository;
import edu.tmu.group67.scrum_development.sprint.model.entity.SprintEntity;
import edu.tmu.group67.scrum_development.sprintbacklog.model.entity.SprintBacklogItemEntity;
import edu.tmu.group67.scrum_development.sprintbacklog.repository.SprintBacklogItemRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BacklogItemServiceTest {

    @Mock BacklogItemRepository backlog;
    @Mock SprintBacklogItemRepository sprintBacklog;
    @InjectMocks BacklogItemService service;

    private final BacklogItemEntity planned =
            BacklogItemEntity.builder().id(1L).effort(3).status(Status.PLANNED).build();

    private void itemIsInSprint(Status sprintStatus) {
        when(backlog.findById(1L)).thenReturn(Optional.of(planned));
        SprintEntity sprint = SprintEntity.builder().status(sprintStatus).isApproved(true).build();
        when(sprintBacklog.findByBacklogItemId_Id(1L))
                .thenReturn(List.of(SprintBacklogItemEntity.builder().sprintId(sprint).build()));
    }

    @Test
    void cannotEditItemInActiveSprint() {
        itemIsInSprint(Status.ACTIVE);

        assertThrows(RuntimeException.class, () -> service.updateBacklogItem(1L, planned));
        verify(backlog, never()).save(any());
    }

    @Test
    void cannotDeleteItemFromAnyApprovedSprint() {
        itemIsInSprint(Status.DONE);

        assertThrows(RuntimeException.class, () -> service.deleteBacklogItem(1L));
        verify(backlog, never()).deleteById(any());
    }

    @Test
    void refusesNegativeEffort() {
        BacklogItemEntity negative = BacklogItemEntity.builder().effort(-1).build();

        assertThrows(RuntimeException.class, () -> service.createBacklogItem(negative));
        verify(backlog, never()).save(any());
    }
}

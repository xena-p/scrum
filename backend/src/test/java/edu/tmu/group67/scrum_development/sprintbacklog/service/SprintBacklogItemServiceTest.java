package edu.tmu.group67.scrum_development.sprintbacklog.service;

import edu.tmu.group67.scrum_development.enums.Status;
import edu.tmu.group67.scrum_development.productbacklog.model.entity.BacklogItemEntity;
import edu.tmu.group67.scrum_development.productbacklog.repository.BacklogItemRepository;
import edu.tmu.group67.scrum_development.sprint.model.entity.SprintEntity;
import edu.tmu.group67.scrum_development.sprint.repository.SprintRepository;
import edu.tmu.group67.scrum_development.sprintbacklog.model.entity.SprintBacklogItemEntity;
import edu.tmu.group67.scrum_development.sprintbacklog.repository.SprintBacklogItemRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SprintBacklogItemServiceTest {

    @Mock SprintBacklogItemRepository sprintBacklog;
    @Mock SprintRepository sprints;
    @Mock BacklogItemRepository backlog;
    @InjectMocks SprintBacklogItemService service;

    private BacklogItemEntity item(long id, int effort) {
        return BacklogItemEntity.builder().id(id).effort(effort).status(Status.PLANNED).build();
    }

    // A 10 hr proposal that already holds a 6 hr item
    private void proposalWithSixHoursUsed(BacklogItemEntity toAdd) {
        SprintEntity sprint = SprintEntity.builder().id(1L).capacity(10).status(Status.PLANNED).build();
        when(sprints.findById(1L)).thenReturn(Optional.of(sprint));
        when(backlog.findById(2L)).thenReturn(Optional.of(toAdd));
        when(sprintBacklog.findBySprintId_Id(1L)).thenReturn(List.of(
                SprintBacklogItemEntity.builder().sprintId(sprint).backlogItemId(item(1, 6)).build()));
    }

    private SprintBacklogItemEntity entry(Status sprintStatus) {
        SprintBacklogItemEntity entry = SprintBacklogItemEntity.builder()
                .id(5L)
                .sprintId(SprintEntity.builder().status(sprintStatus).build())
                .backlogItemId(item(1, 6))
                .status(Status.IN_PROGRESS)
                .build();
        when(sprintBacklog.findById(5L)).thenReturn(Optional.of(entry));
        return entry;
    }

    @Test
    void addAllowsItemThatExactlyFillsCapacity() {
        proposalWithSixHoursUsed(item(2, 4));
        when(sprintBacklog.save(any())).thenAnswer(call -> call.getArgument(0));

        assertEquals(4, service.addItemToSprint(1L, 2L).getPlannedEffort());
    }

    @Test
    void addRefusesItemOverCapacity() {
        proposalWithSixHoursUsed(item(2, 5));

        assertThrows(RuntimeException.class, () -> service.addItemToSprint(1L, 2L));
        verify(sprintBacklog, never()).save(any());
    }

    @Test
    void lockedItemCannotBeRemoved() {
        entry(Status.ACTIVE).setLocked(true);

        assertThrows(RuntimeException.class, () -> service.removeItemFromSprint(5L));
        verify(sprintBacklog, never()).deleteById(any());
    }

    @Test
    void recordsActualHours() {
        SprintBacklogItemEntity entry = entry(Status.ACTIVE);

        service.recordActualEffort(5L, 7);

        assertEquals(7, entry.getActualEffort());
    }

    @Test
    void refusesNegativeHours() {
        entry(Status.ACTIVE);

        assertThrows(RuntimeException.class, () -> service.recordActualEffort(5L, -1));
    }

    @Test
    void refusesHoursOutsideActiveSprint() {
        entry(Status.DONE);

        assertThrows(RuntimeException.class, () -> service.recordActualEffort(5L, 3));
    }

    @Test
    void markDoneStampsCompletionAndClosesBacklogItem() {
        SprintBacklogItemEntity entry = entry(Status.ACTIVE);

        service.markItemDone(5L);

        assertEquals(Status.DONE, entry.getStatus());
        assertNotNull(entry.getCompletedAt());
        assertEquals(Status.DONE, entry.getBacklogItemId().getStatus());
    }
}

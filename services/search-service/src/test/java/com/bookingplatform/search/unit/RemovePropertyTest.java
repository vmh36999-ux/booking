package com.bookingplatform.search.unit;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.bookingplatform.search.application.coordination.SearchMutationLock;
import com.bookingplatform.search.application.usecase.RemoveProperty;
import com.bookingplatform.search.domain.model.EventVersions;
import com.bookingplatform.search.domain.port.PropertyIndex;
import com.bookingplatform.search.support.IndexTestData;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RemovePropertyTest {

    private final PropertyIndex index = mock(PropertyIndex.class);
    private final SearchMutationLock mutationLock = new SearchMutationLock();
    private final RemoveProperty useCase = new RemoveProperty(index, mutationLock);

    @Test
    void deletesThePropertyWithTheVersionOfTheEvent() {
        UUID id = UUID.randomUUID();

        useCase.handle(id, IndexTestData.at(30));

        verify(index).delete(id, EventVersions.of(IndexTestData.at(30)));
    }

    @Test
    void differentEventsGiveDifferentVersionsSoALateDeleteCannotRemoveANewerPublication() {
        UUID id = UUID.randomUUID();

        useCase.handle(id, IndexTestData.at(10));
        useCase.handle(id, IndexTestData.at(40));

        verify(index).delete(id, EventVersions.of(IndexTestData.at(10)));
        verify(index).delete(id, EventVersions.of(IndexTestData.at(40)));
    }
}

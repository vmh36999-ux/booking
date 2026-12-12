package com.bookingplatform.search.unit;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.bookingplatform.events.pricing.PriceChanged;
import com.bookingplatform.search.application.coordination.SearchMutationLock;
import com.bookingplatform.search.application.usecase.UpdatePrice;
import com.bookingplatform.search.domain.model.EventVersions;
import com.bookingplatform.search.domain.model.PriceSignal;
import com.bookingplatform.search.domain.port.PropertyIndex;
import com.bookingplatform.search.domain.port.SignalStore;
import com.bookingplatform.search.support.IndexTestData;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class UpdatePriceTest {

    private final PropertyIndex index = mock(PropertyIndex.class);
    private final SignalStore signals = mock(SignalStore.class);
    private final SearchMutationLock mutationLock = new SearchMutationLock();
    private final UpdatePrice useCase = new UpdatePrice(index, signals, mutationLock);

    private final UUID id = UUID.randomUUID();

    @Test
    void savesThePriceAndAppliesItToTheDocument() {
        PriceChanged event = new PriceChanged(id, 900_000, "VND", IndexTestData.at(20));
        PriceSignal expected = new PriceSignal(900_000, "VND", EventVersions.of(IndexTestData.at(20)));
        when(signals.savePrice(id, expected)).thenReturn(true);

        useCase.handle(event, IndexTestData.at(20));

        verify(index).applyPrice(id, expected);
    }

    @Test
    void anOlderOrDuplicatePriceIsIgnoredCompletely() {
        PriceChanged event = new PriceChanged(id, 900_000, "VND", IndexTestData.at(20));
        when(signals.savePrice(any(), any())).thenReturn(false);

        useCase.handle(event, IndexTestData.at(20));

        verify(index, never()).applyPrice(any(), any());
    }

    @Test
    void aPriceForAPropertyNotInTheIndexIsStillSavedForLater() {
        PriceChanged event = new PriceChanged(id, 900_000, "VND", IndexTestData.at(20));
        when(signals.savePrice(any(), any())).thenReturn(true);
        when(index.applyPrice(any(), any())).thenReturn(false);

        useCase.handle(event, IndexTestData.at(20));

        verify(signals).savePrice(any(), any());
    }
}

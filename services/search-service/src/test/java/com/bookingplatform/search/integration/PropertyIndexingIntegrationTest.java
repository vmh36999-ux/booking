package com.bookingplatform.search.integration;

import static com.bookingplatform.search.support.IndexTestData.at;
import static com.bookingplatform.search.support.IndexTestData.snapshot;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bookingplatform.events.pricing.PriceChanged;
import com.bookingplatform.search.application.usecase.IndexProperty;
import com.bookingplatform.search.application.usecase.QueryIndex;
import com.bookingplatform.search.application.usecase.RemoveProperty;
import com.bookingplatform.search.application.usecase.UpdatePrice;
import com.bookingplatform.search.domain.exception.PropertyNotIndexedException;
import com.bookingplatform.search.domain.model.IndexedProperty;
import com.bookingplatform.search.domain.port.IndexAdmin;
import com.bookingplatform.search.domain.port.SignalStore;
import com.bookingplatform.search.support.ElasticsearchSupport;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Các use case lập chỉ mục với Elasticsearch THẬT: đăng, sửa, gỡ, đổi giá;
 * trùng sự kiện; sự kiện đảo thứ tự.
 * Sự kiện được tạo bằng cách gọi thẳng use case với thời điểm tự chọn (at(10)
 * là 10 giây sau mốc).
 * Cần Docker đang chạy.
 */
@SpringBootTest(properties = "spring.kafka.listener.auto-startup=false")
class PropertyIndexingIntegrationTest {

    static final ElasticsearchSupport.Namespace NS = ElasticsearchSupport.newNamespace();

    @DynamicPropertySource
    static void elasticsearch(DynamicPropertyRegistry registry) {
        ElasticsearchSupport.register(registry, NS);
    }

    @Autowired
    IndexProperty indexProperty;

    @Autowired
    RemoveProperty removeProperty;

    @Autowired
    UpdatePrice updatePrice;

    @Autowired
    QueryIndex queryIndex;

    @Autowired
    IndexAdmin admin;

    @Autowired
    SignalStore signals;

    // ----------------------------------------------------------------- tiện ích

    private List<String> idsFound(String text, String city) {
        admin.refresh();
        return queryIndex.search(text, city, 100).hits().stream().map(IndexedProperty::id).toList();
    }

    private Map<String, Object> source(UUID id) {
        return queryIndex.get(id);
    }

    private boolean isIndexed(UUID id) {
        try {
            queryIndex.get(id);
            return true;
        } catch (PropertyNotIndexedException e) {
            return false;
        }
    }

    private PriceChanged price(UUID id, long amount, int seconds) {
        return new PriceChanged(id, amount, "VND", at(seconds));
    }

    // ----------------------------------------------------------------- đăng, tìm
    // thấy, gỡ

    @Test
    void aPublishedPropertyIsFoundByItsName() {
        UUID id = UUID.randomUUID();

        indexProperty.handle(snapshot(id, "Sunrise Hotel Unique", "Da Nang", 1_200_000), at(0));

        assertThat(idsFound("Sunrise Unique", null)).contains(id.toString());
    }

    @Test
    void searchIgnoresVietnameseDiacriticsInBothDirections() {
        UUID id = UUID.randomUUID();
        indexProperty.handle(snapshot(id, "Khách sạn Biển Xanh Zeta", "Đà Nẵng", 800_000), at(0));

        assertThat(idsFound("khach san bien xanh zeta", null)).as("gõ không dấu tìm tên có dấu")
                .contains(id.toString());
        assertThat(idsFound("Biển Xanh Zeta", null)).as("gõ có dấu").contains(id.toString());
        assertThat(idsFound("Zeta", "da nang")).as("lọc thành phố không dấu").contains(id.toString());
        assertThat(idsFound("Zeta", "Hà Nội")).as("thành phố khác thì không khớp").doesNotContain(id.toString());
    }

    @Test
    void theDocumentHasEveryFieldOfTheMapping() {
        UUID id = UUID.randomUUID();
        indexProperty.handle(snapshot(id, "Field Check Hotel", "Hue", 650_000), at(0));

        Map<String, Object> doc = source(id);

        assertThat(doc).containsEntry("name", "Field Check Hotel").containsEntry("city", "Hue")
                .containsEntry("country", "VN")
                .containsEntry("currency", "VND").containsEntry("max_guests", 4).containsEntry("review_count", 0);
        assertThat(((Number) doc.get("price_from")).longValue()).isEqualTo(650_000L);
        assertThat(doc.get("amenities")).isEqualTo(List.of("WIFI", "POOL"));
        assertThat(doc.get("location")).isEqualTo(Map.of("lat", 16.0544, "lon", 108.2022));
        assertThat(doc).containsKey("indexed_at").doesNotContainKey("rating");
    }

    @Test
    void anUpdateChangesTheDocumentAndTheOldNameNoLongerMatches() {
        UUID id = UUID.randomUUID();
        indexProperty.handle(snapshot(id, "Tentoonya Lodge", "Da Lat", 500_000), at(0));
        indexProperty.handle(snapshot(id, "Renamed Chalet", "Da Lat", 550_000), at(10));

        assertThat(source(id)).containsEntry("name", "Renamed Chalet");
        assertThat(idsFound("Tentoonya", null)).doesNotContain(id.toString());
        assertThat(idsFound("Chalet", null)).contains(id.toString());
    }

    @Test
    void anUnpublishedPropertyDisappearsFromTheIndex() {
        UUID id = UUID.randomUUID();
        indexProperty.handle(snapshot(id, "Vanishing Inn", "Hoi An", 900_000), at(0));
        assertThat(idsFound("Vanishing", null)).contains(id.toString());

        removeProperty.handle(id, at(10));

        assertThat(isIndexed(id)).isFalse();
        assertThat(idsFound("Vanishing", null)).doesNotContain(id.toString());
    }

    @Test
    void unpublishingAPropertyThatWasNeverIndexedIsHarmless() {
        removeProperty.handle(UUID.randomUUID(), at(10));
    }

    @Test
    void aPropertyCanBePublishedAgainAfterBeingUnpublished() {
        UUID id = UUID.randomUUID();
        indexProperty.handle(snapshot(id, "Phoenix Hotel", "Nha Trang", 1_000_000), at(0));
        removeProperty.handle(id, at(10));

        indexProperty.handle(snapshot(id, "Phoenix Hotel Reborn", "Nha Trang", 1_100_000), at(20));

        assertThat(source(id)).containsEntry("name", "Phoenix Hotel Reborn");
    }

    // ----------------------------------------------------------------- idempotent
    // và sai thứ tự

    @Test
    void theSameEventDeliveredTwiceChangesNothingAndIsNotAnError() {
        UUID id = UUID.randomUUID();
        indexProperty.handle(snapshot(id, "Original Name", "Hue", 500_000), at(0));
        indexProperty.handle(snapshot(id, "Second Name", "Hue", 500_000), at(10));

        indexProperty.handle(snapshot(id, "Original Name", "Hue", 500_000), at(0)); // giao lại sự kiện cũ

        assertThat(source(id)).containsEntry("name", "Second Name");
    }

    @Test
    void anOlderUpdateArrivingLateDoesNotOverwriteNewerData() {
        UUID id = UUID.randomUUID();
        indexProperty.handle(snapshot(id, "Name at 0", "Hue", 500_000), at(0));
        indexProperty.handle(snapshot(id, "Name at 20", "Hue", 500_000), at(20));

        indexProperty.handle(snapshot(id, "Name at 10 late", "Hue", 500_000), at(10));

        assertThat(source(id)).containsEntry("name", "Name at 20");
    }

    @Test
    void aLateUpdateCannotResurrectAnUnpublishedProperty() {
        UUID id = UUID.randomUUID();
        indexProperty.handle(snapshot(id, "Zombie Hotel", "Hue", 500_000), at(0));
        removeProperty.handle(id, at(30));

        indexProperty.handle(snapshot(id, "Zombie Hotel late update", "Hue", 500_000), at(20));

        assertThat(isIndexed(id)).as("sự kiện sửa đến muộn không được làm sống lại khách sạn đã gỡ").isFalse();
    }

    @Test
    void aLateUnpublishDoesNotRemoveANewerPublication() {
        UUID id = UUID.randomUUID();
        indexProperty.handle(snapshot(id, "Comeback Hotel", "Hue", 500_000), at(0));
        removeProperty.handle(id, at(10));
        indexProperty.handle(snapshot(id, "Comeback Hotel again", "Hue", 500_000), at(20));

        removeProperty.handle(id, at(10)); // lệnh gỡ cũ giao lại

        assertThat(isIndexed(id)).isTrue();
        assertThat(source(id)).containsEntry("name", "Comeback Hotel again");
    }

    // ----------------------------------------------------------------- giá

    @Test
    void aPriceChangeUpdatesTheIndexedPrice() {
        UUID id = UUID.randomUUID();
        indexProperty.handle(snapshot(id, "Price Test Hotel", "Hue", 1_200_000), at(0));

        updatePrice.handle(price(id, 900_000, 5), at(5));

        Map<String, Object> doc = source(id);
        assertThat(((Number) doc.get("price_from")).longValue()).isEqualTo(900_000L);
        assertThat(doc).containsKey("price_version");
    }

    @Test
    void aPriceReportedBeforeThePropertyIsPublishedIsNotLost() {
        UUID id = UUID.randomUUID();
        updatePrice.handle(price(id, 700_000, 5), at(5));
        assertThat(isIndexed(id)).as("giá không tự tạo ra khách sạn trong index").isFalse();

        indexProperty.handle(snapshot(id, "Late Publisher", "Hue", 1_200_000), at(10));

        assertThat(((Number) source(id).get("price_from")).longValue())
                .as("dùng giá của pricing, không phải giá trong ảnh chụp").isEqualTo(700_000L);
    }

    @Test
    void theSnapshotPriceDoesNotOverwriteANewerPriceFromPricingOnLaterUpdates() {
        UUID id = UUID.randomUUID();
        indexProperty.handle(snapshot(id, "Sticky Price Hotel", "Hue", 1_200_000), at(0));
        updatePrice.handle(price(id, 900_000, 5), at(5));

        indexProperty.handle(snapshot(id, "Sticky Price Hotel renamed", "Hue", 1_200_000), at(10));

        Map<String, Object> doc = source(id);
        assertThat(doc).containsEntry("name", "Sticky Price Hotel renamed");
        assertThat(((Number) doc.get("price_from")).longValue()).isEqualTo(900_000L);
    }

    @Test
    void anOlderPriceArrivingLateIsIgnored() {
        UUID id = UUID.randomUUID();
        indexProperty.handle(snapshot(id, "Order Test Hotel", "Hue", 1_200_000), at(0));
        updatePrice.handle(price(id, 800_000, 20), at(20));

        updatePrice.handle(price(id, 500_000, 10), at(10)); // cũ hơn, đến muộn
        updatePrice.handle(price(id, 800_000, 20), at(20)); // trùng

        assertThat(((Number) source(id).get("price_from")).longValue()).isEqualTo(800_000L);
        assertThat(signals.findPrice(id)).hasValueSatisfying(p -> assertThat(p.priceFromMinor()).isEqualTo(800_000L));
    }

    @Test
    void thePriceOfAnUnknownPropertyIsKeptInTheSignalStore() {
        UUID id = UUID.randomUUID();

        updatePrice.handle(price(id, 650_000, 5), at(5));

        assertThat(signals.findPrice(id)).hasValueSatisfying(p -> {
            assertThat(p.priceFromMinor()).isEqualTo(650_000L);
            assertThat(p.currency()).isEqualTo("VND");
        });
    }

    // ----------------------------------------------------------------- tìm kiếm
    // quản trị

    @Test
    void theCityFilterOnlyReturnsPropertiesOfThatCity() {
        UUID inHue = UUID.randomUUID();
        UUID inSapa = UUID.randomUUID();
        indexProperty.handle(snapshot(inHue, "Cityfilter Gamma One", "Huế", 500_000), at(0));
        indexProperty.handle(snapshot(inSapa, "Cityfilter Gamma Two", "Sa Pa", 500_000), at(0));

        List<String> hue = idsFound("Gamma", "hue");

        assertThat(hue).contains(inHue.toString()).doesNotContain(inSapa.toString());
    }

    @Test
    void aMissingPropertyIsNotFound() {
        assertThatThrownBy(() -> queryIndex.get(UUID.randomUUID())).isInstanceOf(PropertyNotIndexedException.class);
    }
}

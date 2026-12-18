package org.sgaa.event.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import org.sgaa.common.file.ImageUploadService;
import org.sgaa.event.entity.EventRegistration;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class EventDto {
    private EventDto() {}

    public record Item(long id, String title, Long categoryId, String categoryName, String summary, String location,
            LocalDateTime startTime, LocalDateTime endTime, LocalDateTime regDeadline, int capacity, int registeredCount,
            String status, String phase, String phaseText, boolean started, boolean showInBanner) {}

    public record Option(long id, String title) {}
    public record Photo(long id, String title, String url, String thumbUrl) {}
    public record Options(List<Option> photos, List<Option> articles) {}

    public record Detail(Item event, String content, ImageUploadService.Result cover, String bannerNotice,
            List<Photo> photos, List<Option> articles, Receipt registration) {}

    public record Receipt(long id, int attendees, LocalDateTime createTime, boolean checkedIn) {}

    public record Save(@NotBlank @Size(max = 100) String title, @NotNull Long categoryId, Long coverFileId,
            @Size(max = 300) String summary, @Size(max = 50000) String content,
            @NotBlank @Size(max = 200) String location, @NotNull LocalDateTime startTime,
            @NotNull LocalDateTime endTime, @NotNull LocalDateTime regDeadline, @NotNull @Min(0) Integer capacity,
            @NotNull Boolean showInBanner, @Size(max = 100) String bannerNotice,
            List<@NotNull Long> photoIds, List<@NotNull Long> articleIds) {}

    public record Status(@NotBlank String status) {}
    public record CheckIn(@NotNull Boolean checkedIn) {}

    public record Register(String name, String phone, BigDecimal attendees, @Size(max = 200) String remark) {}

    public record Row(long id, String name, String phone, int attendees, String remark, LocalDateTime createTime,
            boolean checkedIn, LocalDateTime checkedInAt) {
        public static Row from(EventRegistration r) {
            return new Row(r.getId(), r.getName(), r.getPhone(), r.getAttendees(), r.getRemark(), r.getCreateTime(),
                    r.getCheckedIn(), r.getCheckedInAt());
        }
    }
}

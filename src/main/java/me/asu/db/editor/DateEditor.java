package me.asu.db.editor;

import java.beans.PropertyEditorSupport;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.time.temporal.TemporalAccessor;
import java.util.Date;

public class DateEditor extends PropertyEditorSupport {
    private static final DateTimeFormatter[] TIMESTAMP_FORMATS = {
            DateTimeFormatter.ISO_DATE_TIME,
            new DateTimeFormatterBuilder().append(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
                    .appendOffset("+HHmm", "Z").toFormatter()
    };

    @Override
    public void setValue(Object value) {
        if (value == null || value instanceof Date) {
            super.setValue(value);
        } else {
            setAsText(value.toString());
        }
    }

    @Override
    public void setAsText(String text) {
        if (text == null) throw new IllegalArgumentException("Date or time is required");
        ZoneId zone = ZoneId.systemDefault();
        String timestamp = text.replace(' ', 'T');
        for (DateTimeFormatter format : TIMESTAMP_FORMATS) {
            try {
                TemporalAccessor parsed = format.parseBest(timestamp, OffsetDateTime::from, LocalDateTime::from);
                if (parsed instanceof OffsetDateTime withOffset) {
                    super.setValue(Date.from(withOffset.toInstant()));
                } else {
                    super.setValue(Date.from(LocalDateTime.from(parsed).atZone(zone).toInstant()));
                }
                return;
            } catch (DateTimeParseException ignored) {
                // Try the next supported format.
            }
        }
        try {
            super.setValue(Date.from(LocalDate.parse(text).atStartOfDay(zone).toInstant()));
            return;
        } catch (DateTimeParseException ignored) {
            // Try a time without a date.
        }
        try {
            LocalDateTime time = LocalTime.parse(text).atDate(LocalDate.ofEpochDay(0));
            super.setValue(Date.from(time.atZone(zone).toInstant()));
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Invalid date or time: " + text, e);
        }
    }
}

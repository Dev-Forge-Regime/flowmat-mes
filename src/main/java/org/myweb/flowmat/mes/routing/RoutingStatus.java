package org.myweb.flowmat.mes.routing;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.util.Locale;

/** {@code draft → approved → retired}. Only a draft's content changes. */
public enum RoutingStatus {
    DRAFT,
    APPROVED,
    RETIRED;

    public String code() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Stored in lowercase. */
    @Converter(autoApply = true)
    public static class Column implements AttributeConverter<RoutingStatus, String> {
        @Override
        public String convertToDatabaseColumn(RoutingStatus status) {
            return status == null ? null : status.code();
        }

        @Override
        public RoutingStatus convertToEntityAttribute(String code) {
            return code == null ? null : valueOf(code.toUpperCase(Locale.ROOT));
        }
    }
}

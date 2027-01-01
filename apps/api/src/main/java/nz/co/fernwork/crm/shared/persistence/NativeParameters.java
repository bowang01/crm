package nz.co.fernwork.crm.shared.persistence;

import java.util.Optional;
import java.util.UUID;
import org.hibernate.query.TypedParameterValue;
import org.hibernate.type.StandardBasicTypes;

/** Arguments for native queries whose type Hibernate cannot infer, such as a null id. */
public final class NativeParameters {

    private NativeParameters() {}

    /** A uuid argument that may be null: PostgreSQL still gets the type. */
    public static TypedParameterValue<UUID> uuid(Optional<UUID> value) {
        return TypedParameterValue.of(StandardBasicTypes.UUID, value.orElse(null));
    }
}

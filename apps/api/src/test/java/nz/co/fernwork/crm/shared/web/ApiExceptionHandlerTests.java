package nz.co.fernwork.crm.shared.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;

class ApiExceptionHandlerTests {

    private static ResponseEntity<ProblemDetail> handle(String constraint) {
        return new ApiExceptionHandler()
                .handleDataIntegrity(new DataIntegrityViolationException(
                        "refused", new ConstraintViolationException("refused", new SQLException(), constraint)));
    }

    @Test
    void aClashOnTheCustomerEmailIndexIsADuplicateEmail() {
        ResponseEntity<ProblemDetail> response = handle("ux_customers_email");

        assertThat(response.getStatusCode().value()).isEqualTo(409);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getProperties()).containsEntry("code", "DUPLICATE_EMAIL");
    }

    @Test
    void otherConstraintsAreAConflict() {
        ResponseEntity<ProblemDetail> response = handle("fk_customers_source");

        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getProperties()).containsEntry("code", "CONFLICT");
    }
}

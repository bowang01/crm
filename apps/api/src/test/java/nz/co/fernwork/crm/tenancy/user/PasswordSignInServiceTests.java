package nz.co.fernwork.crm.tenancy.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import nz.co.fernwork.crm.IntegrationTest;
import nz.co.fernwork.crm.TestData;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class PasswordSignInServiceTests {

    @Autowired
    PasswordSignInService passwordSignInService;

    @Autowired
    TestData testData;

    @Autowired
    JdbcClient jdbcClient;

    @Test
    void parallelAttemptsCannotPassTheLimit() throws Exception {
        String email = testData.uniqueEmail();
        UUID user = testData.createUser(email);

        List<Callable<Boolean>> attempts = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            attempts.add(() -> passwordSignInService
                    .verifyCredentials(email, "wrong-password")
                    .isPresent());
        }
        try (ExecutorService pool = Executors.newFixedThreadPool(10)) {
            for (Future<Boolean> result : pool.invokeAll(attempts)) {
                assertThat(result.get()).isFalse();
            }
        }

        Map<String, Object> row = jdbcClient
                .sql("select access_failed_count, lockout_end from users where id = ?")
                .param(user)
                .query()
                .singleRow();
        assertThat(row.get("access_failed_count")).isEqualTo(PasswordSignInService.MAX_ATTEMPTS);
        assertThat(row.get("lockout_end")).isNotNull();
        assertThat(passwordSignInService.verifyCredentials(email, TestData.PASSWORD))
                .isEmpty();
    }

    @Test
    void aCorrectPasswordStartsTheCountAgain() {
        String email = testData.uniqueEmail();
        UUID user = testData.createUser(email);
        passwordSignInService.verifyCredentials(email, "wrong-password");

        assertThat(passwordSignInService.verifyCredentials(email, TestData.PASSWORD))
                .contains(user);
        Integer failures = jdbcClient
                .sql("select access_failed_count from users where id = ?")
                .param(user)
                .query(Integer.class)
                .single();
        assertThat(failures).isZero();
    }
}

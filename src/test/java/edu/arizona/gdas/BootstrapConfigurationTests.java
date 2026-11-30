package edu.arizona.gdas;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.env.MockEnvironment;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BootstrapConfigurationTests {
    @Test void freshDatabaseStillRequiresAnExplicitAdministratorPassword() {
        var admissions = mock(AdmissionsService.class);
        var db = mock(JdbcTemplate.class);
        when(admissions.database()).thenReturn(db);
        when(db.queryForObject("SELECT COUNT(*) FROM accounts", Integer.class)).thenReturn(0);
        var seed = new SeedData(admissions, new MockEnvironment());
        var failure = assertThrows(IllegalStateException.class, seed::run);
        assertTrue(failure.getMessage().contains("GDAS_ADMIN_PASSWORD"));
        verify(admissions, never()).register(anyMap());
    }
}


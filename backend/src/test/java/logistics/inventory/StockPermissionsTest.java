package logistics.inventory;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;

import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "dispatch.enabled=false")
@AutoConfigureMockMvc
class StockPermissionsTest {
    private static final String STOCK = "/api/warehouses/1/inventory/NOTEBOOK";

    @Autowired MockMvc mvc;
    @MockitoBean StockRepository stock;

    @Test
    void anonymousCallerMustSignIn() throws Exception {
        mvc.perform(get(STOCK)).andExpect(status().isUnauthorized());
        verifyNoInteractions(stock);
    }

    @Test
    void customerCanReadStock() throws Exception {
        when(stock.findQuantity(1, "NOTEBOOK")).thenReturn(Optional.of(12));
        mvc.perform(get(STOCK).with(user("customer").roles("CUSTOMER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.availableQuantity").value(12));
    }

    @Test
    void partnerCanReadOwnProfileButCannotAccessStock() throws Exception {
        var partner = user("partner@example.org").roles("PARTNER");
        mvc.perform(get("/api/auth/me").with(partner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.email").value("partner@example.org"));
        mvc.perform(get(STOCK).with(partner)).andExpect(status().isForbidden());
        verifyNoInteractions(stock);
    }

    @Test
    void onlyAdminWithCsrfCanWriteStock() throws Exception {
        for (String role : new String[]{"CUSTOMER", "PARTNER"}) {
            mvc.perform(put(STOCK).with(user("reader").roles(role)).with(csrf())
                    .contentType("application/json").content("{\"availableQuantity\":12}"))
                    .andExpect(status().isForbidden());
        }
        var admin = user("admin").roles("ADMIN");
        mvc.perform(put(STOCK).with(admin).contentType("application/json").content("{\"availableQuantity\":12}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(stock);

        when(stock.setQuantity(1, "NOTEBOOK", 12)).thenReturn(true);
        mvc.perform(put(STOCK).with(admin).with(csrf())
                .contentType("application/json").content("{\"availableQuantity\":12}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.availableQuantity").value(12));
        verify(stock).setQuantity(1, "NOTEBOOK", 12);
    }
}

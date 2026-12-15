package thesisbench.servlet;

import org.springframework.test.context.ActiveProfiles;

@ActiveProfiles({"dev", "virtual"})
class VirtualCheckoutIntegrationTest extends AbstractCheckoutServletIntegrationTest {

    @Override
    protected String expectedThreadModel() {
        return "virtual";
    }
}

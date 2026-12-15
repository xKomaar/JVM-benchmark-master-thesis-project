package thesisbench.servlet;

import org.springframework.test.context.ActiveProfiles;

@ActiveProfiles({"dev", "platform"})
class PlatformCheckoutIntegrationTest extends AbstractCheckoutServletIntegrationTest {

    @Override
    protected String expectedThreadModel() {
        return "platform";
    }
}

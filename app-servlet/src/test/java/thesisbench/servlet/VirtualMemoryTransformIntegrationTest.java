package thesisbench.servlet;

import org.springframework.test.context.ActiveProfiles;

@ActiveProfiles("virtual")
class VirtualMemoryTransformIntegrationTest extends AbstractMemoryTransformServletIntegrationTest {

    @Override
    protected String expectedThreadModel() {
        return "virtual";
    }
}

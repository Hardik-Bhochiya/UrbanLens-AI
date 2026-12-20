package com.urbanlens.assignment;

import com.urbanlens.category.service.CategoryService;
import com.urbanlens.complaint.port.ComplaintRoutingHook;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class DefaultComplaintRoutingHook implements ComplaintRoutingHook {
    private static final Logger log = LoggerFactory.getLogger(DefaultComplaintRoutingHook.class);
    private final CategoryService categories;

    public DefaultComplaintRoutingHook(CategoryService categories) {
        this.categories = categories;
    }

    @Override
    public void onComplaintSubmitted(UUID municipalityId, UUID complaintId, UUID categoryId) {
        categories.resolveRoutingDepartment(municipalityId, categoryId)
                .ifPresent(route -> log.atDebug()
                        .addKeyValue("complaintId", complaintId)
                        .addKeyValue("departmentCode", route.departmentCode())
                        .addKeyValue("fallbackToDefaultTriage", route.fallbackToDefaultTriage())
                        .log("Resolved initial complaint routing target"));
    }
}

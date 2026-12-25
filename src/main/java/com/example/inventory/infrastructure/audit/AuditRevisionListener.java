package com.example.inventory.infrastructure.audit;

import com.example.inventory.infrastructure.persistence.jpa.AuditRevisionEntity;
import org.hibernate.envers.RevisionListener;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

public class AuditRevisionListener implements RevisionListener {

    /** Recorded when no user is behind the change, for example in scheduled jobs. */
    public static final String BACKGROUND_AUTHOR = "system";

    @Override
    public void newRevision(Object revisionEntity) {
        if (revisionEntity instanceof AuditRevisionEntity auditRevisionEntity) {
            auditRevisionEntity.setUserName(currentAuthor());
        }
    }

    private static String currentAuthor() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || authentication instanceof AnonymousAuthenticationToken) {
            return BACKGROUND_AUTHOR;
        }
        return authentication.getName();
    }
}

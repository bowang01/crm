package nz.co.fernwork.crm.messaging.template;

import java.util.UUID;

/** A template as the queries select it. */
record MessageTemplateRow(
        UUID id, MessageChannel channel, String name, String subject, String body, String bodyHtml, int version) {}

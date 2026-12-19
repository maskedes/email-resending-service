export interface AttachmentInput {
    name?: string;
    filename?: string;
    content: string;
    content_type?: string;
}
export interface NormalizedAttachment {
    name: string;
    content: string;
    mimeType: string;
    bytes: number;
}
export declare function normalizeAttachments(input: unknown): NormalizedAttachment[] | undefined;
export interface SendEmailInput {
    from?: string;
    to: string;
    subject: string;
    html?: string;
    text?: string;
    reply_to?: string;
    tags?: Record<string, string>;
    attachments?: AttachmentInput[];
    scheduleInMs?: number;
}
export interface EmailRecord {
    id: string;
    api_key_id: string;
    from_email: string;
    from_name: string | null;
    to_email: string;
    subject: string;
    html: string | null;
    text: string | null;
    status: string;
    created_at: string;
    sent_at: string | null;
    delivered_at: string | null;
    error_message: string | null;
    metadata: any;
}
export declare function parseFrom(from?: string): {
    email: string;
    name: string;
};
/** Persist first, then enqueue. A queue failure is made visible and is never silently retried by the API. */
export declare function sendEmail(apiKeyId: string, input: SendEmailInput): Promise<EmailRecord>;
export declare function addEmailEvent(emailId: string, event: string, details?: string): Promise<void>;
export declare function recordEmailSuccess(emailId: string, messageId: string): Promise<void>;
export declare function recordEmailFailure(emailId: string, errorMessage: string): Promise<void>;
export declare function getEmailById(id: string): Promise<EmailRecord | null>;
export declare function getEmailsByApiKeyId(apiKeyId: string, limit?: number, offset?: number): Promise<EmailRecord[]>;
export declare function getEmailEvents(emailId: string): Promise<any[]>;
export interface EmailStats {
    total: number;
    sent: number;
    failed: number;
    queued: number;
}
export declare function getEmailStats(apiKeyId: string): Promise<EmailStats>;
//# sourceMappingURL=emailService.d.ts.map
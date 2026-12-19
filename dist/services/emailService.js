"use strict";
Object.defineProperty(exports, "__esModule", { value: true });
exports.normalizeAttachments = normalizeAttachments;
exports.parseFrom = parseFrom;
exports.sendEmail = sendEmail;
exports.addEmailEvent = addEmailEvent;
exports.recordEmailSuccess = recordEmailSuccess;
exports.recordEmailFailure = recordEmailFailure;
exports.getEmailById = getEmailById;
exports.getEmailsByApiKeyId = getEmailsByApiKeyId;
exports.getEmailEvents = getEmailEvents;
exports.getEmailStats = getEmailStats;
const node_crypto_1 = require("node:crypto");
const config_1 = require("../config");
const supabase_1 = require("../database/supabase");
const emailQueue_1 = require("../queue/emailQueue");
const webhookService_1 = require("./webhookService");
const IMAGE_MIME_TYPES = [
    'image/jpeg', 'image/png', 'image/gif', 'image/webp',
    'image/bmp', 'image/svg+xml',
];
function detectImageMime(bytes) {
    if (bytes.length >= 3 && bytes[0] === 0xff && bytes[1] === 0xd8 && bytes[2] === 0xff)
        return 'image/jpeg';
    if (bytes.length >= 4 && bytes[0] === 0x89 && bytes[1] === 0x50 && bytes[2] === 0x4e && bytes[3] === 0x47)
        return 'image/png';
    if (bytes.length >= 4 && bytes.toString('ascii', 0, 4) === 'GIF8')
        return 'image/gif';
    if (bytes.length >= 12 && bytes.toString('ascii', 0, 4) === 'RIFF' && bytes.toString('ascii', 8, 12) === 'WEBP')
        return 'image/webp';
    if (bytes.length >= 2 && bytes.toString('ascii', 0, 2) === 'BM')
        return 'image/bmp';
    const head = bytes.toString('utf8', 0, Math.min(bytes.length, 100)).trimStart();
    if (head.startsWith('<svg') || head.startsWith('<?xml') || head.startsWith('\uFEFF<svg'))
        return 'image/svg+xml';
    return null;
}
function normalizeAttachments(input) {
    if (input === undefined || input === null)
        return undefined;
    if (!Array.isArray(input) || input.length === 0)
        throw new Error('attachments must be a non-empty array of { name, content } objects');
    if (input.length > 5)
        throw new Error('Too many attachments (max 5).');
    let totalBytes = 0;
    const out = [];
    for (const item of input) {
        if (!item || typeof item !== 'object')
            throw new Error('Each attachment must be an object with a base64 "content".');
        const a = item;
        const name = (a.name || a.filename || '').toString().trim();
        if (!name)
            throw new Error('Each attachment needs a "name" (or "filename").');
        if (typeof a.content !== 'string' || !a.content.trim())
            throw new Error(`Attachment "${name}" is missing base64 "content".`);
        const encoded = a.content.trim();
        if (!/^(?:[A-Za-z0-9+/]{4})*(?:[A-Za-z0-9+/]{2}==|[A-Za-z0-9+/]{3}=)?$/.test(encoded)) {
            throw new Error(`Attachment "${name}" has invalid base64 content.`);
        }
        const bytes = Buffer.from(encoded, 'base64');
        if (!bytes.length)
            throw new Error(`Attachment "${name}" has invalid base64 content.`);
        if (bytes.length > 2 * 1024 * 1024)
            throw new Error(`Attachment "${name}" exceeds the 2 MB per-file limit.`);
        totalBytes += bytes.length;
        if (totalBytes > 8 * 1024 * 1024)
            throw new Error('Attachments exceed the 8 MB total limit.');
        const mime = detectImageMime(bytes);
        if (!mime || !IMAGE_MIME_TYPES.includes(mime)) {
            throw new Error(`Attachment "${name}" is not an accepted image. Allowed: JPEG, PNG, GIF, WebP, BMP, SVG.`);
        }
        if (mime === 'image/svg+xml') {
            const svg = bytes.toString('utf8');
            if (/<script\b/i.test(svg) || /\bon[a-z]+\s*=/i.test(svg) || /javascript\s*:/i.test(svg)) {
                throw new Error(`Attachment "${name}" (SVG) contains active content and was rejected.`);
            }
        }
        out.push({ name, content: encoded, mimeType: mime, bytes: bytes.length });
    }
    return out;
}
function normalizeEmailLiteralIp(email) {
    const ipv4LiteralMatch = email.match(/^(?<local>[^@]+)@(?<ip>(?:\d{1,3}\.){3}\d{1,3})$/);
    if (ipv4LiteralMatch && ipv4LiteralMatch.groups)
        return `${ipv4LiteralMatch.groups.local}@[ ${ipv4LiteralMatch.groups.ip} ]`.replace(/[\[\] ]/g, (m) => m === '[' || m === ']' ? m : '');
    return email;
}
function parseFrom(from) {
    let email = config_1.config.defaultFrom.email;
    let name = config_1.config.defaultFrom.name;
    if (from) {
        const match = from.match(/^(.*?)<([^>]+)>$/);
        if (match) {
            name = match[1].trim().replace(/"/g, '') || config_1.config.defaultFrom.name;
            if (!config_1.config.enforcePlatformFrom)
                email = normalizeEmailLiteralIp(match[2].trim());
        }
        else if (from.includes('@') && !config_1.config.enforcePlatformFrom) {
            email = normalizeEmailLiteralIp(from.trim());
        }
    }
    else {
        email = normalizeEmailLiteralIp(email);
    }
    return { email, name };
}
/** Persist first, then enqueue. A queue failure is made visible and is never silently retried by the API. */
async function sendEmail(apiKeyId, input) {
    const id = (0, node_crypto_1.randomUUID)();
    const { email, name } = parseFrom(input.from);
    const scheduledAt = typeof input.scheduleInMs === 'number' && input.scheduleInMs > 0
        ? new Date(Date.now() + input.scheduleInMs).toISOString()
        : null;
    const metadata = {};
    if (input.reply_to)
        metadata._reply_to = String(input.reply_to).trim();
    if (input.tags && typeof input.tags === 'object')
        metadata.tags = input.tags;
    const attachments = normalizeAttachments(input.attachments);
    if (attachments)
        metadata.attachments = attachments;
    const metadataValue = Object.keys(metadata).length ? metadata : null;
    const sb = (0, supabase_1.getSupabase)();
    const { error: insertError } = await sb.from('emails').insert({
        id, api_key_id: apiKeyId, from_email: email, from_name: name,
        to_email: input.to, subject: input.subject,
        html: input.html || null, text: input.text || null,
        metadata: metadataValue, scheduled_at: scheduledAt,
    });
    if (insertError)
        throw new Error(`Failed to persist email: ${insertError.message}`);
    await addEmailEvent(id, 'queued', 'Email queued for delivery');
    try {
        await (0, emailQueue_1.enqueueEmail)({ emailId: id }, { delay: input.scheduleInMs });
    }
    catch (err) {
        const msg = err instanceof Error ? err.message : String(err);
        const { error: updateError } = await sb.from('emails')
            .update({ status: 'failed', error_message: `Delivery queue unavailable: ${msg}` }).eq('id', id);
        if (updateError)
            console.error('[email] failed to persist queue failure:', updateError.message);
        await addEmailEvent(id, 'failed', 'Message recorded but not queued; queue unavailable.');
        throw err;
    }
    const { data, error: readError } = await sb.from('emails').select('*').eq('id', id).single();
    if (readError || !data)
        throw new Error(`Email was queued but could not be reloaded: ${readError?.message || 'record missing'}`);
    return data;
}
async function addEmailEvent(emailId, event, details) {
    const sb = (0, supabase_1.getSupabase)();
    const { error } = await sb.from('email_events').insert({ email_id: emailId, event, details: details || null });
    if (error)
        throw new Error(`Failed to record email event "${event}": ${error.message}`);
    (0, webhookService_1.dispatchWebhooks)(emailId, event, details).catch(() => { });
}
async function recordEmailSuccess(emailId, messageId) {
    const sb = (0, supabase_1.getSupabase)();
    const { error } = await sb.from('emails').update({ status: 'sent', sent_at: new Date().toISOString() }).eq('id', emailId);
    if (error)
        throw new Error(`Failed to persist provider acceptance: ${error.message}`);
    await addEmailEvent(emailId, 'sent', `Accepted by delivery provider; provider message ID: ${messageId}`);
}
async function recordEmailFailure(emailId, errorMessage) {
    const sb = (0, supabase_1.getSupabase)();
    const { error } = await sb.from('emails').update({ status: 'failed', error_message: errorMessage }).eq('id', emailId);
    if (error)
        throw new Error(`Failed to persist email failure: ${error.message}`);
    await addEmailEvent(emailId, 'failed', errorMessage);
}
async function getEmailById(id) {
    const sb = (0, supabase_1.getSupabase)();
    const { data, error } = await sb.from('emails').select('*').eq('id', id).maybeSingle();
    if (error)
        throw new Error(`Failed to load email: ${error.message}`);
    return data;
}
async function getEmailsByApiKeyId(apiKeyId, limit = 50, offset = 0) {
    const sb = (0, supabase_1.getSupabase)();
    const { data, error } = await sb.from('emails').select('*').eq('api_key_id', apiKeyId)
        .order('created_at', { ascending: false }).range(offset, offset + limit - 1);
    if (error)
        throw error;
    return (data || []);
}
async function getEmailEvents(emailId) {
    const sb = (0, supabase_1.getSupabase)();
    const { data, error } = await sb.from('email_events').select('*').eq('email_id', emailId).order('timestamp', { ascending: true });
    if (error)
        throw error;
    return data || [];
}
async function getEmailStats(apiKeyId) {
    const sb = (0, supabase_1.getSupabase)();
    const countStatus = async (status) => {
        let query = sb.from('emails').select('id', { count: 'exact', head: true }).eq('api_key_id', apiKeyId);
        if (status)
            query = query.eq('status', status);
        const { count, error } = await query;
        if (error)
            throw new Error(`Failed to load email statistics: ${error.message}`);
        return count || 0;
    };
    const [total, sent, failed, queued] = await Promise.all([
        countStatus(), countStatus('sent'), countStatus('failed'), countStatus('queued'),
    ]);
    return { total, sent, failed, queued };
}
//# sourceMappingURL=emailService.js.map
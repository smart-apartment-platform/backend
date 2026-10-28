package vn.edu.srp.agent.guard;

/** Muc dung hom nay (ngay gio Viet Nam) so voi han muc hieu luc; tra kem ChatReply. */
public record QuotaUsage(long messagesToday, int messageLimit, long tokensToday, int tokenLimit) {}

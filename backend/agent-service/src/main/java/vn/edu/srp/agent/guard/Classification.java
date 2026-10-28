package vn.edu.srp.agent.guard;

/** {@code tokens} = prompt + completion cua lan goi phan loai (0 neu khong co usage/khong goi duoc). */
public record Classification(boolean inScope, String category, long tokens) {}

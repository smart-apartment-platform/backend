package vn.edu.srp.agent.dto;

/** {@code tokens} = prompt + completion cua lan goi phan loai (0 neu khong co usage/khong goi duoc). */
public record Classification(boolean inScope, String category, long tokens) {}

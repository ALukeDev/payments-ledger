package io.github.alukedev.ledger.account;

public final class LockedAccounts {

    private final LockedAccount from;
    private final LockedAccount to;

    LockedAccounts(LockedAccount from, LockedAccount to) {
        this.from = from;
        this.to = to;
    }

    public LockedAccount from() {
        return from;
    }

    public LockedAccount to() {
        return to;
    }
}

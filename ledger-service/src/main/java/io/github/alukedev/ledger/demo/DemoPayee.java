package io.github.alukedev.ledger.demo;

import io.github.alukedev.ledger.account.SampleAccounts;

record DemoPayee(String name, String sortCode, String accountNumber) {

    static final String NAME = "Wren Hartley";
    static final String ACCOUNT_NUMBER = "10203040";
    static final DemoPayee INSTANCE = new DemoPayee(NAME, SampleAccounts.SORT_CODE, ACCOUNT_NUMBER);
}

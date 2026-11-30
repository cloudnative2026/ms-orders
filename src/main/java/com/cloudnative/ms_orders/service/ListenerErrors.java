package com.cloudnative.ms_orders.service;

import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.RecoverableDataAccessException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.transaction.CannotCreateTransactionException;

final class ListenerErrors {
    private ListenerErrors() {}

    // Database outages and lock contention clear up on their own, so the job is worth retrying.
    // Anything else (bad snapshot, missing data, bugs) would fail the same way every time.
    static boolean isRecoverable(Throwable error) {
        for (var e = error; e != null; e = e.getCause()) {
            if (e instanceof TransientDataAccessException || e instanceof RecoverableDataAccessException
                    || e instanceof DataAccessResourceFailureException || e instanceof CannotCreateTransactionException) {
                return true;
            }
        }
        return false;
    }
}

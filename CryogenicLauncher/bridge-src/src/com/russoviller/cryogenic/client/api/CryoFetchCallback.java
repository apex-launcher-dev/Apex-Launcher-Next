package com.russoviller.cryogenic.client.api;

/** API 4: result of {@link CryoClient#fetch} / {@link CryoClient#post}. Game thread. */
public interface CryoFetchCallback {
    /**
     * @param ok     true for HTTP 2xx
     * @param status HTTP status (0 = no connection)
     * @param body   response text ("" on errors)
     */
    void onResult(boolean ok, int status, String body);
}

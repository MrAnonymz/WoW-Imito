package com.winlator.xserver.errors;

/** Core X11 error 16: a request's encoded length does not match its payload. */
public final class BadLength extends XRequestError {
    public BadLength() { super(16, 0); }
}

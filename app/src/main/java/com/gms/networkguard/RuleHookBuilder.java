package com.gms.networkguard;

import java.lang.reflect.Executable;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Objects;

import io.github.libxposed.api.XposedInterface;

final class RuleHookBuilder implements XposedInterface.HookBuilder {
    private XposedInterface.HookBuilder delegate;
    private final HookStatus status;
    private final String target;
    private final Executable method;
    private String id = "";

    RuleHookBuilder(XposedInterface.HookBuilder delegate, HookStatus status, String target, Executable method) {
        this.delegate = delegate;
        this.status = status;
        this.target = target;
        this.method = method;
    }

    @Override
    public XposedInterface.HookBuilder setPriority(int priority) {
        delegate = delegate.setPriority(priority);
        return this;
    }

    @Override
    public XposedInterface.HookBuilder setExceptionMode(XposedInterface.ExceptionMode mode) {
        delegate = delegate.setExceptionMode(mode);
        return this;
    }

    @Override
    public XposedInterface.HookBuilder setId(String id) {
        this.id = id;
        delegate = delegate.setId(id);
        return this;
    }

    @Override
    public XposedInterface.HookHandle intercept(XposedInterface.Hooker hooker) {
        String key = key(method, id);
        status.rule(target, key, false);
        XposedInterface.HookHandle result = Objects.requireNonNull(delegate.intercept(hooker));
        status.rule(target, key, true);
        return result;
    }

    static String key(Executable method, String id) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest((method.toGenericString() + "|" + id).getBytes(StandardCharsets.UTF_8));
            StringBuilder value = new StringBuilder(64);
            for (byte item : digest) {
                value.append(Character.forDigit((item >>> 4) & 15, 16));
                value.append(Character.forDigit(item & 15, 16));
            }
            return value.toString();
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }
}

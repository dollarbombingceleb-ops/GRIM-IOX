package com.grimsystems.iosstatusbar;

interface IGrimShell {
    boolean hide(IBinder client, boolean deep) = 1;
    void restore() = 2;
    void destroy() = 16777114;
}

package com.arslan.fyiwss;

interface IScreenCaptureHelper {
    // Captures the whole display including secure (FLAG_SECURE) layers and returns
    // a pipe that carries one JPEG. Throws IllegalStateException with a reason on failure.
    ParcelFileDescriptor capture() = 2;

    // Shizuku calls this code to end the helper process.
    void destroy() = 16777114;

}

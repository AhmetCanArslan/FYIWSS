package com.arslan.fyiwss;

interface IScreenCaptureHelper {
    // Captures the whole display including secure (FLAG_SECURE) layers and returns
    // a pipe that carries one PNG. Throws IllegalStateException with a reason on failure.
    ParcelFileDescriptor capture() = 2;

}

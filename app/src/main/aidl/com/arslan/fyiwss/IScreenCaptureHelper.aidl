package com.arslan.fyiwss;

interface IScreenCaptureHelper {
    // Captures the whole display including secure (FLAG_SECURE) layers and returns
    // a pipe that carries one JPEG. Throws IllegalStateException with a reason on failure.
    ParcelFileDescriptor capture() = 2;

    // Opens PreviewActivity; an app in the background may not do that itself.
    void openPreview(String component) = 3;

    // Presses the system screenshot key. True once the phone's own tool has saved a picture.
    boolean systemScreenshot() = 4;

    // Shizuku calls this code to end the helper process.
    void destroy() = 16777114;

}

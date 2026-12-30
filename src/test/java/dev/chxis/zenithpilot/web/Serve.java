package dev.chxis.zenithpilot.web;

import dev.chxis.zenithpilot.xaero.SurfaceLog;

import java.nio.file.Files;
import java.nio.file.Path;

/** Only the door for Map Link, on this computer, to try the two together. Arguments: folder with "xaero" in it, port, seconds. */
public final class Serve {
    public static void main(String[] args) throws Exception {
        Path folder = Path.of(args[0]);
        Files.writeString(folder.resolve("website.json"), "{\"port\": " + args[1] + "}");
        WebSite site = new WebSite(WebSettings.load(folder), null, null, null, null, null);
        site.open(new MapLinkDoor(folder, new SurfaceLog(folder.resolve("xaero"), 4000, null)));
        site.start();
        Thread.sleep(Long.parseLong(args[2]) * 1000);
        site.stop();
    }
}

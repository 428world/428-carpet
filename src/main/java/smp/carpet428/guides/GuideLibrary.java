package smp.carpet428.guides;

import java.util.ArrayList;
import java.util.List;

/** Lo que se envía al cliente: las carpetas en orden (también las vacías) y las guías en orden. */
public final class GuideLibrary {
    public List<String> folders = new ArrayList<>();
    public List<GuideDocument> guides = new ArrayList<>();

    public GuideLibrary() { }

    public GuideLibrary(List<String> folders, List<GuideDocument> guides) {
        this.folders = folders;
        this.guides = guides;
    }
}

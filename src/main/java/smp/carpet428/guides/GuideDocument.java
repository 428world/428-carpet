package smp.carpet428.guides;

public final class GuideDocument {
    public String title;
    public String markdown;
    /** Carpeta de la guía; "" si está suelta en la raíz. */
    public String folder = "";

    public GuideDocument() { }

    public GuideDocument(String folder, String title, String markdown) {
        this.folder = folder;
        this.title = title;
        this.markdown = markdown;
    }
}

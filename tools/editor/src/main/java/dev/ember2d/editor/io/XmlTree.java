package dev.ember2d.editor.io;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/**
 * A small XML tree for Tiled files (F-056) that keeps what a DOM would lose: attribute order (the JDK's DOM sorts
 * attributes by name), the original whitespace between elements and comments. Read with {@code javax.xml.stream};
 * written back unchanged except where the editor changed it. Elements the editor creates are indented like Tiled's.
 */
public final class XmlTree {

    /** An XML comment kept in place. */
    public record Comment(String text) {
    }

    /** An element: name, attributes in file order, and children ({@link Element}, {@link Comment} or text). */
    public static final class Element {
        public final String name;
        public final LinkedHashMap<String, String> attrs = new LinkedHashMap<>();
        public final List<Object> children = new ArrayList<>();
        /** Created by the editor (not read from a file): written with Tiled's indentation. */
        public boolean created;
        /** Editor data attached to this element (a tile layer's grid); shared, not copied, by {@link #copy}. */
        public Object userData;

        public Element(String name) {
            this.name = name;
        }

        public String attr(String key) {
            return attrs.get(key);
        }

        public String attrOr(String key, String fallback) {
            String v = attrs.get(key);
            return v == null ? fallback : v;
        }

        /** Sets or (value null) removes an attribute; a new attribute goes last, as Tiled adds it. */
        public void attr(String key, String value) {
            if (value == null) {
                attrs.remove(key);
            } else {
                attrs.put(key, value);
            }
        }

        public List<Element> elements() {
            List<Element> out = new ArrayList<>();
            for (Object c : children) {
                if (c instanceof Element e) {
                    out.add(e);
                }
            }
            return out;
        }

        public Element child(String childName) {
            for (Object c : children) {
                if (c instanceof Element e && e.name.equals(childName)) {
                    return e;
                }
            }
            return null;
        }

        /** The text content (all text children joined). */
        public String text() {
            StringBuilder sb = new StringBuilder();
            for (Object c : children) {
                if (c instanceof String s) {
                    sb.append(s);
                }
            }
            return sb.toString();
        }

        /** Replaces every child with {@code text}. */
        public void text(String text) {
            children.clear();
            children.add(text);
        }

        /** A deep copy; {@code created} flags are kept. */
        public Element copy() {
            Element e = new Element(name);
            e.attrs.putAll(attrs);
            e.created = created;
            e.userData = userData;
            for (Object c : children) {
                e.children.add(c instanceof Element el ? el.copy() : c);
            }
            return e;
        }

        /**
         * Inserts {@code child} before the {@code elementIndex}-th child element (or last), with the whitespace the
         * parent already uses before its child elements, so a file keeps its indentation.
         */
        public void insert(int elementIndex, Element child, int depth) {
            int pos = children.size();
            int seen = 0;
            for (int i = 0; i < children.size(); i++) {
                if (children.get(i) instanceof Element) {
                    if (seen == elementIndex) {
                        pos = i;
                        break;
                    }
                    seen++;
                }
            }
            boolean formatted = children.isEmpty();
            for (Object c : children) {
                if (c instanceof String s && s.isBlank()) {
                    formatted = true;
                    break;
                }
            }
            if (created || !formatted) {   // indented by the writer, or written on one line: no whitespace
                children.add(pos, child);
                return;
            }
            String indent = "\n" + " ".repeat(depth + 1);
            if (pos == children.size()) {
                // after the last element: keep the closing whitespace at the end
                if (!children.isEmpty() && children.get(children.size() - 1) instanceof String tail && tail.isBlank()) {
                    children.add(children.size() - 1, indent);
                    children.add(children.size() - 1, child);
                } else {
                    children.add(indent);
                    children.add(child);
                    children.add("\n" + " ".repeat(depth));
                }
            } else {
                children.add(pos, child);
                children.add(pos + 1, indent);
            }
        }

        /** Removes {@code child} and the whitespace text just before it. */
        public void remove(Element child) {
            int i = indexOfIdentity(child);
            if (i < 0) {
                return;
            }
            children.remove(i);
            if (i > 0 && children.get(i - 1) instanceof String s && s.isBlank()) {
                children.remove(i - 1);
            }
        }

        public int indexOfIdentity(Object child) {
            for (int i = 0; i < children.size(); i++) {
                if (children.get(i) == child) {
                    return i;
                }
            }
            return -1;
        }
    }

    private XmlTree() {
    }

    /** Parses {@code text}; a parse error names the line. */
    public static Element parse(String text, String source) throws IOException {
        XMLInputFactory factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty(XMLInputFactory.IS_COALESCING, true);
        try {
            XMLStreamReader r = factory.createXMLStreamReader(new StringReader(text));
            List<Element> stack = new ArrayList<>();
            Element root = null;
            while (r.hasNext()) {
                int event = r.next();
                switch (event) {
                    case XMLStreamConstants.START_ELEMENT -> {
                        Element e = new Element(r.getLocalName());
                        for (int i = 0; i < r.getAttributeCount(); i++) {
                            e.attrs.put(r.getAttributeLocalName(i), r.getAttributeValue(i));
                        }
                        if (stack.isEmpty()) {
                            root = e;
                        } else {
                            stack.get(stack.size() - 1).children.add(e);
                        }
                        stack.add(e);
                    }
                    case XMLStreamConstants.END_ELEMENT -> stack.remove(stack.size() - 1);
                    case XMLStreamConstants.CHARACTERS, XMLStreamConstants.CDATA, XMLStreamConstants.SPACE -> {
                        if (!stack.isEmpty()) {
                            appendText(stack.get(stack.size() - 1), r.getText());
                        }
                    }
                    case XMLStreamConstants.COMMENT -> {
                        if (!stack.isEmpty()) {
                            stack.get(stack.size() - 1).children.add(new Comment(r.getText()));
                        }
                    }
                    default -> {
                    }
                }
            }
            if (root == null) {
                throw new IOException(source + ": no root element");
            }
            return root;
        } catch (XMLStreamException e) {
            int line = e.getLocation() == null ? -1 : e.getLocation().getLineNumber();
            throw new IOException(source + (line > 0 ? ", line " + line : "") + ": " + e.getMessage(), e);
        }
    }

    private static void appendText(Element e, String text) {
        int last = e.children.size() - 1;
        if (last >= 0 && e.children.get(last) instanceof String s) {
            e.children.set(last, s + text);
        } else {
            e.children.add(text);
        }
    }

    /** Writes the document as Tiled does: the XML declaration, the root element and a final newline. */
    public static String write(Element root) {
        StringBuilder sb = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        write(root, 0, sb);
        return sb.append('\n').toString();
    }

    private static void write(Element e, int depth, StringBuilder sb) {
        sb.append('<').append(e.name);
        for (Map.Entry<String, String> a : e.attrs.entrySet()) {
            sb.append(' ').append(a.getKey()).append("=\"").append(escapeAttr(a.getValue())).append('"');
        }
        if (e.children.isEmpty()) {
            sb.append("/>");
            return;
        }
        sb.append('>');
        if (e.created && e.elements().size() == e.children.size()) {
            // an element the editor built from elements only: indent like Tiled
            for (Object c : e.children) {
                sb.append('\n').append(" ".repeat(depth + 1));
                write((Element) c, depth + 1, sb);
            }
            sb.append('\n').append(" ".repeat(depth));
        } else {
            for (Object c : e.children) {
                if (c instanceof Element child) {
                    write(child, depth + 1, sb);
                } else if (c instanceof Comment comment) {
                    sb.append("<!--").append(comment.text()).append("-->");
                } else {
                    sb.append(escapeText((String) c));
                }
            }
        }
        sb.append("</").append(e.name).append('>');
    }

    public static String escapeAttr(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&' -> sb.append("&amp;");
                case '<' -> sb.append("&lt;");
                case '>' -> sb.append("&gt;");
                case '"' -> sb.append("&quot;");
                case '\n' -> sb.append("&#10;");
                case '\r' -> sb.append("&#13;");
                case '\t' -> sb.append("&#9;");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    public static String escapeText(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}

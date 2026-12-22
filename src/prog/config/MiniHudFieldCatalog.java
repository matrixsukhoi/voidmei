package prog.config;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** MiniHUD 可以自由添加的字段: 各设置面板里的全部 data 行, 复用它们的中文名、单位、精度和显示条件。 */
public final class MiniHudFieldCatalog {
    private final Map<String, FieldDef> fields = new LinkedHashMap<>();

    public static MiniHudFieldCatalog empty() {
        return new MiniHudFieldCatalog();
    }

    public static MiniHudFieldCatalog from(List<ConfigLoader.GroupConfig> configs) {
        MiniHudFieldCatalog catalog = new MiniHudFieldCatalog();
        if (configs != null)
            for (ConfigLoader.GroupConfig g : configs)
                for (FieldDef def : FieldDef.listAll(g.rows, g.title))
                    catalog.fields.putIfAbsent(def.key, def);
        return catalog;
    }

    public List<FieldDef> all() {
        return new ArrayList<>(fields.values());
    }

    public FieldDef get(String key) {
        return fields.get(key);
    }
}

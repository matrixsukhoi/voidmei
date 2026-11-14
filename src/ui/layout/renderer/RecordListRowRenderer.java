package ui.layout.renderer;

import com.alee.laf.combobox.WebComboBox;
import com.alee.laf.panel.WebPanel;

import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;

import prog.config.ConfigLoader.GroupConfig;
import prog.config.ConfigLoader.RowConfig;
import prog.recording.RecordStore;
import prog.util.PropertyBinder;
import ui.replica.ReplicaBuilder;

/**
 * RECORDLIST：records/ 下 .wpr 记录的下拉选择器。
 *
 * <p>按修改时间从新到旧排列，默认选最新一条；选中值写到 {@code selectedRecord}，
 * 由旁边的「导出记录」按钮消费。没有记录时显示禁用占位项。
 */
public class RecordListRowRenderer implements RowRenderer {

    @Override
    public WebPanel render(RowConfig row, GroupConfig groupConfig, RenderContext context) {
        String[] names = RecordStore.listRecordNames();
        boolean empty = names.length == 0;
        String[] items = empty ? new String[] { "（没有记录）" } : names;

        String currentVal = PropertyBinder.getString(groupConfig, row.property, row.getStr());
        String selected = names.length > 0 ? names[0] : items[0]; // 默认最新
        if (!empty) {
            for (String n : names) {
                if (n.equals(currentVal)) {
                    selected = n;
                    break;
                }
            }
        }

        WebPanel itemPanel = ReplicaBuilder.createDropdownItem(row.label, items, row.desc, row.descImg);
        WebComboBox combo = ReplicaBuilder.getComboBox(itemPanel);
        if (combo != null) {
            ReplicaBuilder.registerComboBox(combo);
            combo.setSelectedItem(selected);
            combo.setEnabled(!empty);
            combo.addPopupMenuListener(new PopupMenuListener() {
                @Override
                public void popupMenuWillBecomeVisible(PopupMenuEvent e) {
                    ReplicaBuilder.dismissActivePopups();
                }

                @Override
                public void popupMenuWillBecomeInvisible(PopupMenuEvent e) {
                }

                @Override
                public void popupMenuCanceled(PopupMenuEvent e) {
                }
            });
            if (!empty) {
                final String prop = row.property;
                combo.addActionListener(e -> {
                    if (context.isUpdating())
                        return;
                    Object v = combo.getSelectedItem();
                    if (v != null) {
                        context.syncStringToConfigService(prop, v.toString());
                    }
                    context.onSave();
                });
            }
        }
        return itemPanel;
    }
}

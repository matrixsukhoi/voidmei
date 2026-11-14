package ui.window.record;

import java.awt.BorderLayout;
import java.awt.Dialog;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import javax.swing.JFileChooser;
import javax.swing.JPanel;
import javax.swing.SwingWorker;
import javax.swing.filechooser.FileNameExtensionFilter;

import com.alee.laf.button.WebButton;
import com.alee.laf.combobox.WebComboBox;
import com.alee.laf.label.WebLabel;
import com.alee.laf.panel.WebPanel;
import com.alee.laf.text.WebTextField;

import parser.record.RecordExporter;
import parser.record.WprCodec;
import prog.AlwaysOnTopCoordinator;
import prog.util.Logger;
import ui.util.DialogService;
import ui.util.Toast;

/**
 * 「导出记录」的小对话框：选格式 + 零点经纬度 + 保存路径。
 *
 * <p>不做任何轨迹绘制；导出在后台线程完成，成功用 Toast 提示，失败弹错误框。
 */
public final class RecordExportDialog {
	private static final String[] FORMATS = {
			"TacView ACMI (.acmi)",
			"TacView CSV (.csv)",
			"FlatCSV (.csv)"
	};

	private RecordExportDialog() {
	}

	public static void show(Window parent, File wpr, String latText, String lonText) {
		if (wpr == null || !wpr.isFile()) {
			DialogService.showMessageDialog(parent, "还没有可导出的飞行记录。\n请先在游戏中飞一局（记录开关需开启）。",
					"导出飞行记录", com.alee.laf.optionpane.WebOptionPane.INFORMATION_MESSAGE);
			return;
		}

		AlwaysOnTopCoordinator.getInstance().dialogWillShow();
		try {
			final javax.swing.JDialog dialog = new javax.swing.JDialog(parent, "导出飞行记录",
					Dialog.ModalityType.APPLICATION_MODAL);
			dialog.setDefaultCloseOperation(javax.swing.JDialog.DISPOSE_ON_CLOSE);

			WebPanel content = new WebPanel(new BorderLayout(0, 10));
			content.setBorder(javax.swing.BorderFactory.createEmptyBorder(14, 16, 12, 16));

			JPanel form = new JPanel(new GridBagLayout());
			form.setOpaque(false);
			GridBagConstraints gc = new GridBagConstraints();
			gc.insets = new Insets(4, 4, 4, 8);
			gc.anchor = GridBagConstraints.WEST;
			gc.fill = GridBagConstraints.HORIZONTAL;

			WebLabel fileLabel = new WebLabel("记录文件");
			fileLabel.setFont(prog.Application.defaultFont);
			gc.gridx = 0;
			gc.gridy = 0;
			form.add(fileLabel, gc);
			WebLabel fileValue = new WebLabel(wpr.getName());
			fileValue.setFont(prog.Application.defaultFont);
			gc.gridx = 1;
			gc.weightx = 1;
			form.add(fileValue, gc);

			WebLabel fmtLabel = new WebLabel("格式");
			fmtLabel.setFont(prog.Application.defaultFont);
			gc.gridx = 0;
			gc.gridy = 1;
			gc.weightx = 0;
			form.add(fmtLabel, gc);
			final WebComboBox format = new WebComboBox(FORMATS);
			format.setFont(prog.Application.defaultFont);
			gc.gridx = 1;
			gc.weightx = 1;
			form.add(format, gc);

			WebLabel latLabel = new WebLabel("零点纬度");
			latLabel.setFont(prog.Application.defaultFont);
			gc.gridx = 0;
			gc.gridy = 2;
			gc.weightx = 0;
			form.add(latLabel, gc);
			final WebTextField lat = new WebTextField(16);
			lat.setFont(prog.Application.defaultFont);
			lat.setText(latText == null || latText.trim().isEmpty() ? "55.7558" : latText.trim());
			gc.gridx = 1;
			gc.weightx = 1;
			form.add(lat, gc);

			WebLabel lonLabel = new WebLabel("零点经度");
			lonLabel.setFont(prog.Application.defaultFont);
			gc.gridx = 0;
			gc.gridy = 3;
			gc.weightx = 0;
			form.add(lonLabel, gc);
			final WebTextField lon = new WebTextField(16);
			lon.setFont(prog.Application.defaultFont);
			lon.setText(lonText == null || lonText.trim().isEmpty() ? "37.6173" : lonText.trim());
			gc.gridx = 1;
			gc.weightx = 1;
			form.add(lon, gc);

			WebLabel hint = new WebLabel("8111 没有真实经纬度，导出的是以零点为中心、按地图尺寸缩放的局部坐标。");
			hint.setFont(new Font(prog.Application.defaultFont.getName(), Font.PLAIN,
					Math.max(11, prog.Application.defaultFont.getSize() - 2)));
			hint.setForeground(new java.awt.Color(130, 130, 130));
			gc.gridx = 0;
			gc.gridy = 4;
			gc.gridwidth = 2;
			gc.weightx = 1;
			form.add(hint, gc);

			JPanel buttons = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 8, 0));
			buttons.setOpaque(false);
			final WebButton export = new WebButton("导出");
			export.setFont(prog.Application.defaultFont);
			final WebButton cancel = new WebButton("取消");
			cancel.setFont(prog.Application.defaultFont);
			buttons.add(export);
			buttons.add(cancel);

			content.add(form, BorderLayout.CENTER);
			content.add(buttons, BorderLayout.SOUTH);
			dialog.setContentPane(content);
			dialog.pack();
			dialog.setLocationRelativeTo(parent);
			dialog.setResizable(false);

			cancel.addActionListener(e -> dialog.dispose());
			export.addActionListener(e -> {
				double latV, lonV;
				try {
					latV = Double.parseDouble(lat.getText().trim());
					lonV = Double.parseDouble(lon.getText().trim());
				} catch (NumberFormatException ex) {
					DialogService.showMessageDialog(dialog, "纬度和经度必须是数字。", "导出飞行记录",
							com.alee.laf.optionpane.WebOptionPane.WARNING_MESSAGE);
					return;
				}
				if (latV < -90 || latV > 90 || lonV < -180 || lonV > 180) {
					DialogService.showMessageDialog(dialog, "纬度范围 -90..90，经度 -180..180。", "导出飞行记录",
							com.alee.laf.optionpane.WebOptionPane.WARNING_MESSAGE);
					return;
				}
				int idx = format.getSelectedIndex();
				String ext = idx == 0 ? ".acmi" : ".csv";
				JFileChooser chooser = new JFileChooser(wpr.getParentFile());
				chooser.setDialogTitle("保存导出文件");
				chooser.setSelectedFile(new File(defaultBase(wpr) + ext));
				chooser.setFileFilter(new FileNameExtensionFilter(
						idx == 0 ? "TacView ACMI (*.acmi)" : "CSV (*.csv)", ext.substring(1)));
				if (chooser.showSaveDialog(dialog) != JFileChooser.APPROVE_OPTION)
					return;
				File out = chooser.getSelectedFile();
				if (!out.getName().toLowerCase(java.util.Locale.ROOT).endsWith(ext)) {
					File parentDir = out.getParentFile();
					out = parentDir != null ? new File(parentDir, out.getName() + ext)
							: new File(out.getAbsolutePath() + ext);
				}
				final File target = out;
				final int selected = idx;
				export.setEnabled(false);
				export.setText("导出中…");
				new SwingWorker<Void, Void>() {
					@Override
					protected Void doInBackground() throws Exception {
						WprCodec.WprData data = WprCodec.decode(Files.readAllBytes(wpr.toPath()));
						String text;
						if (selected == 0)
							text = RecordExporter.toAcmi(data, latV, lonV);
						else if (selected == 1)
							text = RecordExporter.toTacviewCsv(data, latV, lonV);
						else
							text = RecordExporter.toFlatCsv(data);
						Files.write(target.toPath(), text.getBytes(StandardCharsets.UTF_8));
						return null;
					}

					@Override
					protected void done() {
						try {
							get();
							Toast.show("已导出: " + target.getName(), 6000);
							dialog.dispose();
						} catch (Exception ex) {
							Logger.warn("RecordExportDialog", "导出失败: " + ex.getMessage());
							export.setEnabled(true);
							export.setText("导出");
							DialogService.showMessageDialog(dialog, "导出失败:\n" + ex.getMessage(),
									"导出飞行记录", com.alee.laf.optionpane.WebOptionPane.ERROR_MESSAGE);
						}
					}
				}.execute();
			});

			dialog.setVisible(true);
		} finally {
			AlwaysOnTopCoordinator.getInstance().dialogDidDismiss();
		}
	}

	private static String defaultBase(File wpr) {
		String n = wpr.getName();
		int dot = n.lastIndexOf('.');
		return dot > 0 ? n.substring(0, dot) : n;
	}
}

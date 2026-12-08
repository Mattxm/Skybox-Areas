package com.skyboxareas;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.CardLayout;
import java.awt.Graphics;
import java.awt.GridLayout;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Component;
import java.awt.Font;
import java.awt.Polygon;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import javax.inject.Inject;
import javax.inject.Singleton;
import javax.swing.AbstractAction;
import javax.swing.BoxLayout;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.DefaultListModel;
import javax.swing.DefaultListCellRenderer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPopupMenu;
import javax.swing.KeyStroke;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.ScrollPaneConstants;
import javax.swing.plaf.basic.BasicComboBoxUI;
import javax.swing.plaf.basic.BasicScrollBarUI;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.Scene;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.worldmap.WorldMap;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.ConfigProfile;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.components.colorpicker.ColorPickerManager;
import net.runelite.client.ui.components.colorpicker.RuneliteColorPicker;
import net.runelite.client.util.Filepath;

@Singleton
final class SkyColorEditor extends PluginPanel
{
	private static final String DEFAULT_ZONE_GROUP = "skybox-areas-regions";
	private static final String PROFILE_SETTINGS_GROUP = "skybox-areas-zone-profiles";
	private static final String DEFAULT_ZONE_PROFILE = "default";
	private static final String PROFILE_BASE = "profileBase";
	private static final String ACTIVE_ZONE_PROFILE = "activeProfile";
	private static final String ZONE_PROFILE_NAMES = "names";
	private static final String CUSTOM_ID_PREFIX = "custom-";
	private static final String DELETED_ZONES = "deletedBundledZones";
	private static final String SAVED_DEFAULTS = "savedDefaults";
	static final int MAX_VERTICES = 256;
	private static final int CHEVRON_WIDTH = 28;
	private static final Color BACKGROUND = new Color(28, 30, 34);
	private static final Color SURFACE = new Color(37, 40, 46);
	private static final Color BORDER = new Color(58, 64, 74);
	private static final Color TEXT = new Color(239, 242, 248);
	private static final Color MUTED = new Color(166, 177, 193);
	private static final Color ACCENT = new Color(146, 188, 255);
	private static final Color SELECTION = new Color(53, 70, 97);
	private final Client client;
	private final ClientThread clientThread;
	private final ClientToolbar toolbar;
	private final ConfigManager configManager;
	private final SkyboxAreasConfig config;
	private final Gson gson;
	private final Entry climateCave;
	private volatile List<Entry> climates;
	private volatile List<Entry> editableSections = List.of();
	private volatile Map<String, Integer> visibleSectionCounts = Map.of();
	private volatile List<Entry> matchOrder = List.of();
	private volatile List<Entry> mapOrder = List.of();
	private Set<String> deletedBundledZones = Set.of();
	private ZoneImport savedDefaults;
	private volatile Map<String, Integer> folderColors = Map.of();
	private final Set<String> expandedFolders = new HashSet<>();
	private final Set<String> collapsedSearchFolders = new HashSet<>();
	private List<Entry> bundledClimates;
	private Long loadedProfileId;
	private final Map<String, ZoneProfile> zoneProfiles = new LinkedHashMap<>();
	private final JComboBox<ZoneProfile> profilePicker = new JComboBox<>();
	private final JButton newZone = new JButton("New Zone");
	private final JButton profileOptions = new JButton("⋯");
	private volatile boolean missingCustomProfileNotice;
	private volatile String activeZoneProfile = DEFAULT_ZONE_PROFILE;
	private volatile String zoneGroup = DEFAULT_ZONE_GROUP;
	private boolean refreshingProfiles;
	private volatile Object profileVersion = new Object();
	private List<Entry> lastClimates;
	private final DefaultListModel<AreaRow> listModel = new DefaultListModel<>();
	private final JList<AreaRow> list = new JList<AreaRow>(listModel)
	{
		@Override public boolean getScrollableTracksViewportWidth() { return true; }

		@Override public String getToolTipText(MouseEvent event)
		{
			int index = locationToIndex(event.getPoint());
			if (index < 0 || !getCellBounds(index, index).contains(event.getPoint())) return null;
			AreaRow row = listModel.get(index);
			if (row.folder && isChevronHit(index, event.getX()))
			{
				return row.expanded ? "Collapse subzones" : "Expand subzones";
			}
			return row.folder ? "Click to preview. Double-click to edit color."
				: row.entry.mapLayer() + " · Priority " + row.entry.priority;
		}
	};
	private final JTextField search = new JTextField()
	{
		@Override protected void paintComponent(Graphics graphics)
		{
			super.paintComponent(graphics);
			if (!getText().isEmpty()) return;
			graphics.setColor(MUTED);
			graphics.drawString("Search zones", getInsets().left,
				(getHeight() - graphics.getFontMetrics().getHeight()) / 2 + graphics.getFontMetrics().getAscent());
		}
	};
	private final JComboBox<String> category = new JComboBox<>(new String[]{"Overworld", "Cave"});
	private final JLabel currentLabel = new JLabel("Default sky");
	private final JLabel currentHex = new JLabel();
	private final JLabel currentSwatch = new JLabel();
	private final JPanel previewBar = new JPanel(new BorderLayout(6, 0));
	private final CardLayout previewLayout = new CardLayout();
	private final JPanel previewSlot = new JPanel(previewLayout);
	private final JLabel previewLabel = new JLabel();
	private final CardLayout listLayout = new CardLayout();
	private final JPanel listPanel = new JPanel(listLayout);
	private final ColorPickerManager colorPickerManager;
	private final NavigationButton navigation;
	private volatile Entry current;
	private final AtomicReference<PreviewState> preview = new AtomicReference<>();
	private final Map<String, RuneliteColorPicker> openColorPickers = new HashMap<>();
	private volatile boolean cave;
	private volatile boolean installed;
	private int displayedColor, transitionFrom, transitionTarget;
	private long transitionStart, transitionDuration;
	private WorldPoint lastPosition;
	private volatile WorldPoint lastResolvedPosition;
	private volatile BoundaryDraft boundaryDraft;
	private Scene lastScene;
	private int lastWorldView;
	private boolean awaitingScene = true;
	private boolean snapOnNextColor;
	private Scene blendScene;
	private List<Entry> blendClimates;
	private Map<String, Integer> blendPalette;
	private boolean blendCustom;
	private int blendPlane, blendWorldView, blendRadius, blendOverworld, blendCave;
	private final int[][] blendTiles = new int[Constants.SCENE_SIZE][];
	private final BlendSample[][] blendedColors = new BlendSample[Constants.SCENE_SIZE + 2][];

	@Inject
	SkyColorEditor(Client client, ClientThread clientThread, ClientToolbar toolbar, ConfigManager configManager, Gson gson,
		SkyboxAreasConfig config,
		ColorPickerManager colorPickerManager)
	{
		super(false);
		this.client = client;
		this.clientThread = clientThread;
		this.toolbar = toolbar;
		this.configManager = configManager;
		this.config = config;
		this.gson = gson;
		this.colorPickerManager = colorPickerManager;
		climateCave = new Entry("Underground", null, Color.BLACK, true, null, "climate_cave");
		loadZoneProfiles();
		reloadClimateGeometry();
		BufferedImage icon = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		Graphics2D graphics = icon.createGraphics();
		graphics.setColor(new Color(112, 168, 230));
		graphics.fillOval(1, 1, 14, 14);
		graphics.setColor(new Color(240, 245, 255));
		graphics.fillOval(6, 5, 7, 5);
		graphics.dispose();
		navigation = NavigationButton.builder().tooltip("Sky colors").icon(icon).priority(8).panel(this).build();
		buildSidebar();
	}

	private void buildSidebar()
	{
		setBackground(BACKGROUND);
		setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
		setLayout(new BorderLayout(0, 8));

		JPanel header = new JPanel();
		header.setOpaque(false);
		header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
		addHeaderRow(header, buildProfilePicker(), 29);
		header.add(javax.swing.Box.createVerticalStrut(6));

		JPanel currentCard = new JPanel(new BorderLayout(8, 0));
		currentCard.setBackground(SURFACE);
		currentCard.setBorder(surfaceBorder(7, 9));
		currentSwatch.setOpaque(true);
		currentSwatch.setPreferredSize(new Dimension(12, 24));
		currentSwatch.setBorder(BorderFactory.createLineBorder(BORDER));
		currentCard.add(currentSwatch, BorderLayout.WEST);

		JPanel currentDetails = new JPanel(new GridLayout(2, 1));
		currentDetails.setOpaque(false);
		JLabel currentCaption = new JLabel("Current zone");
		currentCaption.setForeground(MUTED);
		currentCaption.setFont(currentCaption.getFont().deriveFont(10f));
		currentDetails.add(currentCaption);
		currentLabel.setForeground(TEXT);
		currentLabel.setFont(currentLabel.getFont().deriveFont(Font.BOLD, 12f));
		currentDetails.add(currentLabel);
		currentCard.add(currentDetails, BorderLayout.CENTER);
		currentHex.setForeground(MUTED);
		currentHex.setFont(currentHex.getFont().deriveFont(10f));
		currentCard.add(currentHex, BorderLayout.EAST);
		addHeaderRow(header, currentCard, 43);

		previewBar.setBackground(SELECTION);
		previewBar.setBorder(BorderFactory.createEmptyBorder(2, 8, 2, 2));
		previewLabel.setForeground(TEXT);
		previewLabel.setFont(previewLabel.getFont().deriveFont(11f));
		previewBar.add(previewLabel, BorderLayout.CENTER);
		JButton stopPreview = new JButton("×");
		styleButton(stopPreview, SELECTION, TEXT);
		stopPreview.setBorder(BorderFactory.createEmptyBorder(0, 7, 0, 7));
		stopPreview.setToolTipText("Stop preview (Esc)");
		stopPreview.getAccessibleContext().setAccessibleName("Stop preview");
		stopPreview.addActionListener(e -> clearPreview());
		previewBar.add(stopPreview, BorderLayout.EAST);
		previewSlot.setOpaque(false);
		JLabel zonesLabel = new JLabel("Zones");
		zonesLabel.setForeground(MUTED);
		zonesLabel.setFont(zonesLabel.getFont().deriveFont(Font.BOLD, 11f));
		zonesLabel.setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 0));
		previewSlot.add(zonesLabel, "zones");
		previewSlot.add(previewBar, "preview");
		addHeaderRow(header, previewSlot, 24);

		header.add(javax.swing.Box.createVerticalStrut(8));
		category.getAccessibleContext().setAccessibleName("Map category");
		category.setToolTipText("Filter zones by map category");
		styleDropdown(category);
		category.addActionListener(e -> refreshList());
		addHeaderRow(header, category, 28);
		header.add(javax.swing.Box.createVerticalStrut(4));
		search.getAccessibleContext().setAccessibleName("Search zones");
		search.setBackground(SURFACE);
		search.setForeground(TEXT);
		search.setCaretColor(TEXT);
		search.setBorder(surfaceBorder(5, 8));
		addHeaderRow(header, search, 28);
		add(header, BorderLayout.NORTH);

		list.setBackground(BACKGROUND);
		list.setForeground(TEXT);
		list.setSelectionBackground(SELECTION);
		list.setSelectionForeground(TEXT);
		list.setSelectionMode(javax.swing.ListSelectionModel.SINGLE_SELECTION);
		list.setFixedCellHeight(33);
		list.setCellRenderer(new AreaRenderer());
		javax.swing.ToolTipManager.sharedInstance().registerComponent(list);
		JScrollPane scroll = new JScrollPane(list);
		scroll.setBorder(BorderFactory.createEmptyBorder());
		scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
		scroll.getVerticalScrollBar().setUnitIncrement(33);
		scroll.getVerticalScrollBar().setPreferredSize(new Dimension(8, 0));
		scroll.getVerticalScrollBar().setUI(new BasicScrollBarUI()
		{
			@Override protected void configureScrollBarColors()
			{
				trackColor = BACKGROUND;
				thumbColor = BORDER;
			}
			@Override protected JButton createDecreaseButton(int orientation) { return emptyScrollButton(); }
			@Override protected JButton createIncreaseButton(int orientation) { return emptyScrollButton(); }
		});
		JLabel empty = new JLabel("No matching zones", JLabel.CENTER);
		empty.setForeground(MUTED);
		listPanel.add(scroll, "zones");
		listPanel.add(empty, "empty");
		add(listPanel, BorderLayout.CENTER);

		styleButton(newZone, new Color(53, 103, 173), Color.WHITE);
		newZone.addActionListener(e -> chooseZoneLocation());
		add(newZone, BorderLayout.SOUTH);

		list.addMouseListener(new MouseAdapter()
		{
			@Override public void mousePressed(MouseEvent event) { showRowMenu(event); }
			@Override public void mouseReleased(MouseEvent event) { showRowMenu(event); }
			@Override public void mouseClicked(MouseEvent event)
			{
				if (!SwingUtilities.isLeftMouseButton(event)) return;
				int index = rowAt(event.getPoint());
				if (index < 0) return;
				AreaRow row = listModel.get(index);
				if (row.folder && isChevronHit(index, event.getX()))
				{
					if (event.getClickCount() == 1) toggleFolder(row);
					return;
				}
				if (event.getClickCount() == 1) previewZone(row.entry);
				else if (event.getClickCount() == 2) edit(row.entry);
			}
		});
		bindListAction("openZone", KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), () -> {
			AreaRow row = list.getSelectedValue();
			if (row == null) return;
			edit(row.entry);
		});
		bindListAction("previewZone", KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0), () -> {
			AreaRow row = list.getSelectedValue();
			if (row != null) previewZone(row.entry);
		});
		bindListAction("expandZone", KeyStroke.getKeyStroke(KeyEvent.VK_RIGHT, 0), () -> {
			AreaRow row = list.getSelectedValue();
			if (row != null && row.folder && !row.expanded) toggleFolder(row);
		});
		bindListAction("collapseZone", KeyStroke.getKeyStroke(KeyEvent.VK_LEFT, 0), () -> {
			AreaRow row = list.getSelectedValue();
			if (row != null && row.folder && row.expanded) toggleFolder(row);
		});
		bindListAction("zoneMenu", KeyStroke.getKeyStroke(KeyEvent.VK_F10, KeyEvent.SHIFT_DOWN_MASK), () -> {
			int index = list.getSelectedIndex();
			if (index < 0) return;
			java.awt.Rectangle bounds = list.getCellBounds(index, index);
			zoneMenu(listModel.get(index)).show(list, bounds.x + 12, bounds.y + bounds.height);
		});
		getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
			.put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "stopPreview");
		getActionMap().put("stopPreview", new AbstractAction()
		{
			@Override public void actionPerformed(ActionEvent event) { clearPreview(); }
		});
		search.getDocument().addDocumentListener(new DocumentListener()
		{
			public void insertUpdate(DocumentEvent e) { refreshList(); }
			public void removeUpdate(DocumentEvent e) { refreshList(); }
			public void changedUpdate(DocumentEvent e) { refreshList(); }
		});
		updateCurrentDisplay(current);
		refreshList();
	}

	private JPanel buildProfilePicker()
	{
		JPanel row = new JPanel(new BorderLayout(4, 0));
		row.setOpaque(false);
		styleDropdown(profilePicker);
		profilePicker.getAccessibleContext().setAccessibleName("Skybox Areas profile");
		profilePicker.setToolTipText("Switch Skybox Areas profiles. Right-click for profile options.");
		profilePicker.addActionListener(e -> {
			ZoneProfile selected = (ZoneProfile) profilePicker.getSelectedItem();
			if (!refreshingProfiles && selected != null) selectZoneProfile(selected.id);
		});
		row.add(profilePicker, BorderLayout.CENTER);

		styleButton(profileOptions, SURFACE, TEXT);
		profileOptions.getAccessibleContext().setAccessibleName("Skybox Areas profile options");
		profileOptions.setToolTipText("Profile options");
		row.add(profileOptions, BorderLayout.EAST);

		JPopupMenu options = new JPopupMenu();
		addAction(options, "New Profile", () -> createZoneProfile(false));
		addAction(options, "Duplicate Profile", () -> createZoneProfile(true));
		JMenuItem rename = addAction(options, "Rename Profile", this::renameZoneProfile);
		JMenuItem delete = new JMenuItem("Delete Profile");
		delete.addActionListener(e -> deleteZoneProfile());
		options.add(delete);
		options.addSeparator();
		JMenu export = new JMenu("Export Zones");
		addAction(export.getPopupMenu(), "To File", () -> exportZones(profileOptions));
		addAction(export.getPopupMenu(), "Copy to Clipboard", this::copyZonesToClipboard);
		options.add(export);
		JMenu importMenu = new JMenu("Import Zones");
		addAction(importMenu.getPopupMenu(), "From File", () -> importZones(profileOptions));
		addAction(importMenu.getPopupMenu(), "From Clipboard", () -> importZonesFromClipboard(profileOptions));
		options.add(importMenu);
		options.addSeparator();
		JMenuItem saveDefaults = addAction(options, "Save Defaults", this::saveDefaults);
		JMenuItem restoreDeletedZones = addAction(options, "Restore Deleted Zones", this::restoreDeletedZones);
		JMenuItem resetRegionEdits = addAction(options, "Reset Zones", this::resetRegionEdits);
		SkyboxMenuStyle.apply(options);
		options.addPopupMenuListener(new javax.swing.event.PopupMenuListener()
		{
			@Override public void popupMenuWillBecomeVisible(javax.swing.event.PopupMenuEvent event)
			{
				boolean editable = editableProfile();
				delete.setEnabled(editable);
				rename.setEnabled(editable);
				importMenu.setEnabled(editable);
				saveDefaults.setEnabled(editable);
				restoreDeletedZones.setEnabled(editable);
				resetRegionEdits.setEnabled(editable);
			}
			@Override public void popupMenuWillBecomeInvisible(javax.swing.event.PopupMenuEvent event) { }
			@Override public void popupMenuCanceled(javax.swing.event.PopupMenuEvent event) { }
		});
		profilePicker.setComponentPopupMenu(options);
		for (Component child : profilePicker.getComponents())
		{
			if (child instanceof JComponent) ((JComponent) child).setInheritsPopupMenu(true);
		}
		profileOptions.setComponentPopupMenu(options);
		profileOptions.addActionListener(e -> options.show(profileOptions, 0, profileOptions.getHeight()));
		refreshProfilePicker();
		return row;
	}

	private static void styleDropdown(JComboBox<?> dropdown)
	{
		dropdown.setUI(new BasicComboBoxUI()
		{
			@Override protected JButton createArrowButton()
			{
				JButton arrow = new JButton("▾");
				arrow.setForeground(MUTED);
				arrow.setBackground(SURFACE);
				arrow.setBorder(BorderFactory.createEmptyBorder(0, 5, 0, 5));
				arrow.setBorderPainted(false);
				arrow.setFocusPainted(false);
				arrow.setContentAreaFilled(false);
				arrow.setFocusable(false);
				return arrow;
			}

			@Override public void paintCurrentValueBackground(Graphics graphics, Rectangle bounds, boolean hasFocus)
			{
				graphics.setColor(SURFACE);
				graphics.fillRect(bounds.x, bounds.y, bounds.width, bounds.height);
			}

			@Override public void paintCurrentValue(Graphics graphics, Rectangle bounds, boolean hasFocus)
			{
				super.paintCurrentValue(graphics, bounds, false);
			}
		});
		dropdown.setBorder(BorderFactory.createLineBorder(BORDER));
		dropdown.setBackground(SURFACE);
		dropdown.setForeground(TEXT);
		dropdown.setRenderer(new DefaultListCellRenderer()
		{
			@Override public Component getListCellRendererComponent(JList<?> owner, Object value, int index,
				boolean selected, boolean focused)
			{
				super.getListCellRendererComponent(owner, value, index, selected, false);
				putClientProperty("html.disable", true);
				setBorder(BorderFactory.createEmptyBorder(3, 7, 3, 7));
				setForeground(TEXT);
				setBackground(index >= 0 && selected ? SELECTION : SURFACE);
				return this;
			}
		});
	}

	private static void addHeaderRow(JPanel header, JComponent component, int height)
	{
		component.setAlignmentX(Component.LEFT_ALIGNMENT);
		component.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
		component.setPreferredSize(new Dimension(1, height));
		header.add(component);
	}

	private static javax.swing.border.Border surfaceBorder(int vertical, int horizontal)
	{
		return BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(BORDER, 1, true),
			BorderFactory.createEmptyBorder(vertical, horizontal, vertical, horizontal));
	}

	private void bindListAction(String key, KeyStroke stroke, Runnable action)
	{
		list.getInputMap().put(stroke, key);
		list.getActionMap().put(key, new AbstractAction()
		{
			@Override public void actionPerformed(ActionEvent event) { action.run(); }
		});
	}

	private boolean caveSelected()
	{
		return category.getSelectedIndex() == 1;
	}

	private int rowAt(Point point)
	{
		int index = list.locationToIndex(point);
		return index >= 0 && list.getCellBounds(index, index).contains(point) ? index : -1;
	}

	private boolean isChevronHit(int index, int x)
	{
		java.awt.Rectangle bounds = list.getCellBounds(index, index);
		return x >= bounds.x + bounds.width - CHEVRON_WIDTH;
	}

	private void toggleFolder(AreaRow row)
	{
		Set<String> toggled = search.getText().isBlank() ? expandedFolders : collapsedSearchFolders;
		if (!toggled.add(row.entry.folderKey)) toggled.remove(row.entry.folderKey);
		refreshList();
	}

	private void showRowMenu(MouseEvent event)
	{
		if (!event.isPopupTrigger()) return;
		int index = rowAt(event.getPoint());
		if (index < 0) return;
		list.setSelectedIndex(index);
		zoneMenu(listModel.get(index)).show(list, event.getX(), event.getY());
	}

	private JPopupMenu zoneMenu(AreaRow row)
	{
		Entry entry = row.entry;
		JPopupMenu menu = new JPopupMenu();
		addAction(menu, "Preview color", () -> previewZone(entry));
		if (!editableProfile())
		{
			SkyboxMenuStyle.apply(menu);
			return menu;
		}
		addAction(menu, row.subzone ? "Edit shared color" : "Edit color", () -> edit(entry));
		if (row.subzone) addAction(menu, "Rename Subzone", () -> renameSubzone(entry));
		else addAction(menu, row.folder ? "Rename Folder" : "Rename Zone", () -> renameFolder(entry));
		menu.addSeparator();
		if (!row.subzone)
		{
			addAction(menu, "Add subzone", () -> editBoundary(null, entry));
			addAction(menu, "Reset color", () -> resetFolderColor(entry));
		}
		if (!row.folder)
		{
			addAction(menu, "Set priority", () -> editPriority(entry));
			addAction(menu, entry.isCustom() ? "Edit details and boundary" : "Edit boundary",
				() -> editBoundary(entry, null));
			if (defaultSection(entry.key) != null) addAction(menu, "Restore boundary", () -> restoreBoundary(entry));
		}
		menu.addSeparator();
		addAction(menu, row.subzone ? "Delete subzone" : "Delete zone", () -> deleteZone(entry, row.folder));
		if (!deletedBundledZones.isEmpty()) addAction(menu, "Restore Deleted", this::restoreDeletedZones);
		SkyboxMenuStyle.apply(menu);
		return menu;
	}

	private static JMenuItem addAction(JPopupMenu menu, String title, Runnable action)
	{
		JMenuItem item = new JMenuItem(title);
		item.addActionListener(e -> action.run());
		menu.add(item);
		return item;
	}

	void setEnabledInSidebar(boolean enabled)
	{
		if (enabled == installed) return;
		installed = enabled;
		if (enabled) toolbar.addNavigation(navigation);
		else
		{
			toolbar.removeNavigation(navigation);
			boundaryDraft = null;
			preview.set(null);
			SwingUtilities.invokeLater(this::clearPreview);
		}
	}


	List<Entry> climateEntries() { return mapOrder; }

	// The map cache tracks this immutable snapshot by identity.
	Object mapColorVersion() { return folderColors; }

	void schemeChanged()
	{
		SwingUtilities.invokeLater(() -> {
			clearPreview();

			refreshList();
		});
	}

	void climateProfileChanged()
	{
		profileVersion = new Object();
		boundaryDraft = null;
		SwingUtilities.invokeLater(() -> {
			openColorPickers.clear();
			loadZoneProfiles();
			reloadClimateGeometry();
			refreshProfilePicker();
			notifyIfNoCustomProfile();
			schemeChanged();
		});
	}

	private void loadZoneProfiles()
	{
		zoneProfiles.clear();
		zoneProfiles.put(DEFAULT_ZONE_PROFILE, new ZoneProfile(DEFAULT_ZONE_PROFILE, "Default"));
		String stored = configManager.getConfiguration(PROFILE_SETTINGS_GROUP, ZONE_PROFILE_NAMES);
		boolean seedCustom = stored == null;
		try
		{
			if (stored != null)
			{
				JsonObject names = gson.fromJson(stored, JsonObject.class);
				seedCustom = names.has(DEFAULT_ZONE_PROFILE);
				for (Map.Entry<String, JsonElement> item : names.entrySet())
				{
					String id = item.getKey();
					String name = item.getValue().getAsString();
					if (id.matches("[0-9a-f-]{36}")
						&& !name.isBlank() && name.length() <= 40)
					{
						zoneProfiles.put(id, new ZoneProfile(id, name));
					}
				}
			}
		}
		catch (RuntimeException ignored) { }
		if (seedCustom && zoneProfiles.size() == 1)
		{
			String id = java.util.UUID.randomUUID().toString();
			zoneProfiles.put(id, new ZoneProfile(id, "Custom"));
			saveZoneProfileNames();
		}
		JsonArray seed = null;
		for (String id : zoneProfiles.keySet())
		{
			if (DEFAULT_ZONE_PROFILE.equals(id)) continue;
			String group = DEFAULT_ZONE_GROUP + "-" + id;
			if (configManager.getConfiguration(group, PROFILE_BASE) == null)
			{
				if (seed == null) seed = bundledClimateData();
				configManager.setConfiguration(group, PROFILE_BASE, gson.toJson(seed));
			}
		}
		activateZoneGroup(config.useCustomProfile() ? preferredCustomProfile() : DEFAULT_ZONE_PROFILE);
	}

	private void refreshProfilePicker()
	{
		newZone.setEnabled(editableProfile());
		refreshingProfiles = true;
		try
		{
			profilePicker.setModel(new javax.swing.DefaultComboBoxModel<>(zoneProfiles.values().toArray(new ZoneProfile[0])));
			profilePicker.setSelectedItem(zoneProfiles.get(activeZoneProfile));
		}
		finally
		{
			refreshingProfiles = false;
		}
	}

	private void activateZoneGroup(String id)
	{
		activeZoneProfile = id;
		zoneGroup = DEFAULT_ZONE_PROFILE.equals(id) ? DEFAULT_ZONE_GROUP : DEFAULT_ZONE_GROUP + "-" + id;
	}

	boolean editableProfile()
	{
		return !DEFAULT_ZONE_PROFILE.equals(activeZoneProfile);
	}

	private String preferredCustomProfile()
	{
		String selected = configManager.getConfiguration(PROFILE_SETTINGS_GROUP, ACTIVE_ZONE_PROFILE);
		if (!DEFAULT_ZONE_PROFILE.equals(selected) && zoneProfiles.containsKey(selected)) return selected;

		return zoneProfiles.keySet().stream().filter(id -> !DEFAULT_ZONE_PROFILE.equals(id))
			.findFirst().orElse(DEFAULT_ZONE_PROFILE);
	}

	void customProfileChanged()
	{
		SwingUtilities.invokeLater(() -> {
			if (!usingLoadedProfile()) return;
			if (!config.useCustomProfile()) switchZoneProfile(DEFAULT_ZONE_PROFILE);
			else if (!editableProfile())
			{
				switchZoneProfile(preferredCustomProfile());
				notifyIfNoCustomProfile();
			}
		});
	}

	private void notifyIfNoCustomProfile()
	{
		if (!config.useCustomProfile() || editableProfile()) return;
		missingCustomProfileNotice = true;
		clientThread.invoke(this::showMissingCustomProfileNotice);
	}

	void showMissingCustomProfileNotice()
	{
		if (!missingCustomProfileNotice || client.getGameState() != net.runelite.api.GameState.LOGGED_IN) return;
		missingCustomProfileNotice = false;
		if (config.useCustomProfile() && !editableProfile())
		{
			client.addChatMessage(net.runelite.api.ChatMessageType.GAMEMESSAGE,
				"", "Skybox Areas: Create a new profile to use custom colors.", null);
		}
	}

	private void selectZoneProfile(String id)
	{
		if (!usingLoadedProfile()) return;
		switchZoneProfile(id);
		configManager.setConfiguration(SkyboxAreasConfig.GROUP, "useCustomColors", editableProfile());
	}

	private void switchZoneProfile(String id)
	{
		if (!usingLoadedProfile() || id.equals(activeZoneProfile) || !zoneProfiles.containsKey(id)) return;
		profileVersion = new Object();
		openColorPickers.clear();
		clearPreview();
		boundaryDraft = null;
		activateZoneGroup(id);
		if (editableProfile())
		{
			configManager.setConfiguration(PROFILE_SETTINGS_GROUP, ACTIVE_ZONE_PROFILE, id);
		}
		reloadClimateGeometry();
		refreshProfilePicker();
		refreshList();
	}

	private void createZoneProfile(boolean duplicate)
	{
		if (!usingLoadedProfile()) return;
		Object version = profileVersion;
		boolean blank = false;
		if (!duplicate)
		{
			Object[] options = {"From Default", "Blank", "Cancel"};
			int choice = JOptionPane.showOptionDialog(this, "Choose a starting point for the new profile.",
				"New Profile", JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, options, options[0]);
			if (choice < 0 || choice == 2 || version != profileVersion || !usingLoadedProfile()) return;
			blank = choice == 1;
		}
		String name = requestProfileName(duplicate ? "Duplicate Profile" : "New Profile",
			duplicate ? zoneProfiles.get(activeZoneProfile).name + " copy" : "", null);
		if (name == null || version != profileVersion || !usingLoadedProfile()) return;
		String id = java.util.UUID.randomUUID().toString();
		String destination = DEFAULT_ZONE_GROUP + "-" + id;
		if (duplicate && editableProfile())
		{
			String prefix = zoneGroup + ".";
			for (String fullKey : configManager.getConfigurationKeys(prefix))
			{
				String key = fullKey.substring(prefix.length());
				String value = configManager.getConfiguration(zoneGroup, key);
				if (value != null) configManager.setConfiguration(destination, key, value);
			}
		}
		else
		{
			JsonArray base = blank ? new JsonArray() : bundledClimateData();
			configManager.setConfiguration(destination, PROFILE_BASE, gson.toJson(base));
		}
		zoneProfiles.put(id, new ZoneProfile(id, name));
		saveZoneProfileNames();
		selectZoneProfile(id);
	}

	private void renameZoneProfile()
	{
		if (!editableProfile()) return;
		if (!usingLoadedProfile()) return;
		Object version = profileVersion;
		String id = activeZoneProfile;
		String name = requestProfileName("Rename Profile", zoneProfiles.get(id).name, id);
		if (name == null || version != profileVersion || !usingLoadedProfile()) return;
		zoneProfiles.put(id, new ZoneProfile(id, name));
		saveZoneProfileNames();
		refreshProfilePicker();
	}

	private String requestProfileName(String title, String initial, String editingId)
	{
		while (true)
		{
			String input = JOptionPane.showInputDialog(this, "Profile name", initial);
			if (input == null) return null;
			String name = input.strip();
			boolean duplicate = zoneProfiles.values().stream()
				.anyMatch(profile -> !profile.id.equals(editingId) && profile.name.equalsIgnoreCase(name));
			if (!name.isEmpty() && name.length() <= 40 && !duplicate) return name;
			initial = input;
			JOptionPane.showMessageDialog(this, "Enter a unique profile name between 1 and 40 characters.",
				title, JOptionPane.ERROR_MESSAGE);
		}
	}

	private void deleteZoneProfile()
	{
		if (!usingLoadedProfile() || DEFAULT_ZONE_PROFILE.equals(activeZoneProfile)) return;
		Object version = profileVersion;
		String id = activeZoneProfile;
		String deletedGroup = zoneGroup;
		Object[] options = {"Cancel", "Delete Profile"};
		int choice = JOptionPane.showOptionDialog(this,
			"Delete " + zoneProfiles.get(id).name + " and all its zone edits?",
			"Delete Profile", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[0]);
		if (choice != 1 || version != profileVersion || !usingLoadedProfile()) return;

		zoneProfiles.remove(id);
		switchZoneProfile(config.useCustomProfile() ? preferredCustomProfile() : DEFAULT_ZONE_PROFILE);
		notifyIfNoCustomProfile();
		String prefix = deletedGroup + ".";
		for (String fullKey : configManager.getConfigurationKeys(prefix))
		{
			configManager.unsetConfiguration(deletedGroup, fullKey.substring(prefix.length()));
		}
		saveZoneProfileNames();
		refreshProfilePicker();
	}

	private void saveZoneProfileNames()
	{
		JsonObject names = new JsonObject();
		for (ZoneProfile profile : zoneProfiles.values())
		{
			if (!DEFAULT_ZONE_PROFILE.equals(profile.id)) names.addProperty(profile.id, profile.name);
		}
		configManager.setConfiguration(PROFILE_SETTINGS_GROUP, ZONE_PROFILE_NAMES, gson.toJson(names));
	}

	private static final class ZoneProfile
	{
		final String id;
		final String name;

		ZoneProfile(String id, String name)
		{
			this.id = id;
			this.name = name;
		}

		@Override public String toString()
		{
			return name;
		}
	}

	private void reloadClimateGeometry()
	{
		Long profileId = activeProfileId();
		JsonArray base = editableProfile()
			? gson.fromJson(configManager.getConfiguration(zoneGroup, PROFILE_BASE), JsonArray.class)
			: bundledClimateData();
		bundledClimates = List.copyOf(readClimateGeometry(base));
		if (!editableProfile())
		{
			deletedBundledZones = Set.of();
			savedDefaults = null;
			setClimates(bundledClimates);
			loadedProfileId = profileId;
			return;
		}
		List<Entry> loaded = bundledClimates;
		String saved = configManager.getConfiguration(zoneGroup, "climateGeometry");
		try
		{
			if (saved != null)
			{
				loaded = mergeWithBundled(bundledClimates, readClimateGeometry(gson.fromJson(saved, JsonArray.class)));
			}
		}
		catch (RuntimeException ignored) { }
		String deleted = configManager.getConfiguration(zoneGroup, DELETED_ZONES);
		deletedBundledZones = Set.of();
		try
		{
			if (deleted != null)
			{
				deletedBundledZones = readDeletedZones(gson.fromJson(deleted, JsonArray.class), bundledClimates);
			}
		}
		catch (RuntimeException ignored) { }
		setClimates(loaded);
		loadSavedDefaults();
		loadedProfileId = profileId;
	}

	private List<Entry> mergeWithBundled(List<Entry> defaults, List<Entry> overrides)
	{
		Map<String, Entry> byKey = new LinkedHashMap<>();
		for (Entry entry : overrides) byKey.put(entry.key, entry);
		List<Entry> bundled = new ArrayList<>();
		for (Entry entry : defaults)
		{
			Entry override = byKey.remove(entry.key);
			Entry section = override == null ? entry
				: copySection(entry, override.name, override.group, override.shape);
			if (override != null)
			{
				section.priority = override.priority;
				section.offMapSurface = override.offMapSurface;
			}
			bundled.add(section);
		}
		List<Entry> result = new ArrayList<>();
		for (Entry entry : byKey.values())
		{
			if (entry.isCustom()) result.add(entry);
		}
		result.addAll(bundled);
		return result;
	}

	private static Set<String> readDeletedZones(JsonArray data, List<Entry> defaults)
	{
		Set<String> known = new HashSet<>();
		for (Entry entry : defaults) known.add(entry.key);
		Set<String> deleted = new HashSet<>();
		if (data != null)
		{
			for (JsonElement value : data)
			{
				String id = value.getAsString();
				if (known.contains(id)) deleted.add(id);
			}
		}
		return Set.copyOf(deleted);
	}

	private JsonArray deletedZonesJson()
	{
		JsonArray deleted = new JsonArray();
		deletedBundledZones.stream().sorted().forEach(deleted::add);
		return deleted;
	}

	private void saveDeletedZones()
	{
		if (deletedBundledZones.isEmpty()) configManager.unsetConfiguration(zoneGroup, DELETED_ZONES);
		else configManager.setConfiguration(zoneGroup, DELETED_ZONES, gson.toJson(deletedZonesJson()));
	}

	private void setClimates(List<Entry> sections)
	{
		List<Entry> visible = new ArrayList<>();
		List<Entry> ordered = new ArrayList<>();
		for (Entry entry : sections)
		{
			if (deletedBundledZones.contains(entry.key)) continue;
			ordered.add(entry);
			visible.add(entry);
		}
		updateFolderColors(sections);
		Comparator<Entry> order = Comparator.comparingInt((Entry entry) -> entry.priority).reversed()
			.thenComparing(entry -> !entry.isCustom())
			.thenComparing(entry -> !entry.underground);
		Map<String, Integer> counts = new LinkedHashMap<>();
		for (Entry entry : visible) counts.merge(sectionCountKey(entry), 1, Integer::sum);
		visibleSectionCounts = Map.copyOf(counts);
		editableSections = List.copyOf(visible);
		ordered.sort(order);
		visible.sort(order);
		mapOrder = List.copyOf(visible);
		climates = List.copyOf(sections);
		matchOrder = List.copyOf(ordered);
	}

	private static String sectionCountKey(Entry entry)
	{
		return entry.folderKey + "/" + entry.underground;
	}

	String mapLabel(Entry entry)
	{
		String zone = entry.folderName();
		if (visibleSectionCounts.getOrDefault(sectionCountKey(entry), 1) <= 1) return zone;

		String section = displaySectionName(entry);
		if (section.equalsIgnoreCase(zone)) return zone;
		if (startsWithZoneName(section, zone))
		{
			section = section.substring(zone.length()).strip();
			return section.isEmpty() ? zone : zone + " " + section;
		}
		return zone + " · " + section;
	}

	private String displaySectionName(Entry entry)
	{
		if (visibleSectionCounts.getOrDefault(sectionCountKey(entry), 1) <= 1) return entry.folderName();
		return entry.name.replace('_', ' ').strip();
	}

	private static boolean startsWithZoneName(String section, String zone)
	{
		return section.length() > zone.length() && section.regionMatches(true, 0, zone, 0, zone.length())
			&& !Character.isLetterOrDigit(section.charAt(zone.length()));
	}

	private void updateFolderColors(List<Entry> sections)
	{
		Map<String, Integer> defaults = new LinkedHashMap<>();
		Map<String, Integer> previous = new LinkedHashMap<>();
		for (Entry entry : bundledClimates) defaults.putIfAbsent(entry.folderKey, entry.defaultColor);
		for (Entry entry : sections)
		{
			defaults.putIfAbsent(entry.folderKey, entry.defaultColor);
			if (entry.color != null && !java.util.Objects.equals(entry.color, entry.defaultColor))
			{
				previous.putIfAbsent(entry.folderKey, entry.color);
			}
		}
		for (Map.Entry<String, Integer> folder : defaults.entrySet())
		{
			String saved = editableProfile() ? configManager.getConfiguration(zoneGroup, folderConfigKey(folder.getKey())) : null;
			Integer value = previous.getOrDefault(folder.getKey(), folder.getValue());
			try { if (saved != null) value = Integer.parseInt(saved, 16) & 0xffffff; }
			catch (NumberFormatException ignored) { }
			folder.setValue(value);
		}
		folderColors = Map.copyOf(defaults);
	}

	private static String folderConfigKey(String folderKey)
	{
		return "folder_" + Base64.getUrlEncoder().withoutPadding()
			.encodeToString(folderKey.getBytes(StandardCharsets.UTF_8));
	}

	private Long activeProfileId()
	{
		ConfigProfile profile = configManager.getProfile();
		return profile == null ? null : profile.getId();
	}

	private JsonArray bundledClimateData()
	{
		InputStream input = SkyColorEditor.class.getResourceAsStream("climate-sky-regions.json");
		if (input == null) throw new IllegalStateException("Climate sky regions are missing");
		try (InputStreamReader reader = new InputStreamReader(input, StandardCharsets.UTF_8))
		{
			return gson.fromJson(reader, JsonArray.class);
		}
		catch (java.io.IOException ex)
		{
			throw new IllegalStateException("Could not read climate sky regions", ex);
		}
	}

	private List<Entry> readClimateGeometry(JsonArray data)
	{
		List<Entry> result = new ArrayList<>();
		for (JsonElement element : data)
		{
			var object = element.getAsJsonObject();
			String id = object.get("id").getAsString();
			boolean underground = object.has("underground") && object.get("underground").getAsBoolean();
			String group = object.has("group") ? object.get("group").getAsString() : null;
			Entry entry = new Entry(object.get("name").getAsString(), null,
				Color.decode("#" + object.get("color").getAsString()), underground, group, "climate_" + id);
			entry.offMapSurface = object.has("offMapSurface") && object.get("offMapSurface").getAsBoolean();
			if (object.has("priority")) entry.priority = object.get("priority").getAsInt();
			List<Point> points = new ArrayList<>();
			for (JsonElement vertex : object.getAsJsonArray("vertices"))
			{
				JsonArray pair = vertex.getAsJsonArray();
				points.add(new Point(pair.get(0).getAsInt(), pair.get(1).getAsInt()));
			}
			entry.shape = polygon(points);
			if (!validShape(entry.shape)) throw new IllegalArgumentException("Invalid climate outline: " + entry.name);
			result.add(entry);
		}
		return result;
	}

	void confirmPointDeletion(Entry entry, Polygon updated)
	{
		if (!editableProfile()) return;
		Object version = profileVersion;
		SwingUtilities.invokeLater(() -> {
			if (version != profileVersion || !usingLoadedProfile() || !isActiveSection(entry)) return;
			Object[] options = {"Cancel", "Delete Point"};
			int choice = JOptionPane.showOptionDialog(this, "Remove this boundary point from " + displaySectionName(entry) + "?",
				"Delete Point", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[0]);
			if (choice == 1 && version == profileVersion) replaceShape(entry, updated);
		});
	}

	void replaceShape(Entry entry, Polygon shape)
	{
		if (!editableProfile()) return;
		if (!SwingUtilities.isEventDispatchThread())
		{
			Object version = profileVersion;
			SwingUtilities.invokeLater(() -> {
				if (version == profileVersion) replaceShape(entry, shape);
			});
			return;
		}
		if (!isActiveSection(entry) || loadedProfileId == null || !loadedProfileId.equals(activeProfileId())) return;
		Entry replacement = withShape(entry, shape);
		saveBoundary(entry, replacement);
	}

	private void saveBoundary(Entry previous, Entry replacement)
	{
		List<Entry> updated = new ArrayList<>(climates);
		int index = previous == null ? -1 : updated.indexOf(previous);
		if (previous != null && index < 0) return;
		if (previous == null) updated.add(0, replacement);
		else updated.set(index, replacement);
		boolean selected = previous != null && selectedEntry() == previous;
		if (previous != null && !previous.folderKey.equals(replacement.folderKey))
		{
			if (!folderColors.containsKey(replacement.folderKey))
			{
				configManager.setConfiguration(zoneGroup, folderConfigKey(replacement.folderKey),
					String.format("%06X", previous.effectiveColor()));
			}
			removeEmptyFolderColor(updated, previous.folderKey);
		}
		setClimates(updated);
		if (previous != null) replacePreviewEntry(previous, replacement);
		if (previous == null) search.setText("");
		refreshList();
		if (selected || previous == null)
		{
			expandedFolders.add(replacement.folderKey);
			refreshList();
			selectRow(replacement, false);
		}
		saveClimateGeometry();
	}

	private Entry withShape(Entry entry, Polygon shape)
	{
		return withBoundary(entry, entry.name, shape);
	}

	private Entry withBoundary(Entry entry, String name, Polygon shape)
	{
		return copySection(entry, name, entry.group, shape);
	}

	private Entry copySection(Entry entry, String name, String group, Polygon shape)
	{
		Entry replacement = new Entry(name, null, new Color(entry.defaultColor), entry.underground,
			group, entry.key);
		replacement.offMapSurface = entry.offMapSurface;
		replacement.priority = entry.priority;
		replacement.color = entry.color;
		replacement.shape = shape;
		return replacement;
	}

	private void saveClimateGeometry()
	{
		JsonArray data = new JsonArray();
		for (Entry entry : climates)
		{
			boolean changed = true;
			for (Entry bundled : bundledClimates)
			{
				if (entry.key.equals(bundled.key))
				{
					changed = entry.priority != bundled.priority || entry.offMapSurface != bundled.offMapSurface
						|| !sameShape(entry.shape, bundled.shape) || !entry.name.equals(bundled.name) || !java.util.Objects.equals(entry.group, bundled.group);
					break;
				}
			}
			if (!changed) continue;
			data.add(serializeZone(entry, entry.defaultColor));
		}
		if (data.size() == 0)
		{
			configManager.unsetConfiguration(zoneGroup, "climateGeometry");
		}
		else
		{
			configManager.setConfiguration(zoneGroup, "climateGeometry", gson.toJson(data));
		}
	}

	private JsonObject serializeZone(Entry entry, int color)
	{
		JsonObject object = new JsonObject();
		object.addProperty("name", entry.name);
		if (entry.group != null) object.addProperty("group", entry.group);
		object.addProperty("id", entry.key.substring("climate_".length()));
		object.addProperty("color", String.format("%06X", color));
		object.addProperty("priority", entry.priority);
		if (entry.underground) object.addProperty("underground", true);
		if (entry.offMapSurface) object.addProperty("offMapSurface", true);
		Polygon shape = entry.shape;
		JsonArray vertices = new JsonArray();
		for (int i = 0; i < shape.npoints; i++)
		{
			JsonArray pair = new JsonArray();
			pair.add(shape.xpoints[i]);
			pair.add(shape.ypoints[i]);
			vertices.add(pair);
		}
		object.add("vertices", vertices);
		return object;
	}

	private void exportZones(JButton button)
	{
		if (!usingLoadedProfile() || !button.isEnabled()) return;
		Object version = profileVersion;
		List<Filepath> selected = new Filepath.Chooser()
			.setIsOpen()
			.setAcceptsDirectories()
			.setDialogTitle("Choose a folder for the zone export")
			.showDialog(this);
		if (selected.isEmpty() || version != profileVersion || !usingLoadedProfile()) return;
		Filepath target = exportFile(selected.get(0));
		if (target == null) return;
		boolean replace = target.exists();
		if (replace)
		{
			Object[] options = {"Cancel", "Replace"};
			int choice = JOptionPane.showOptionDialog(this, "Replace " + target.getFileName() + "?",
				"Export Zones", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[0]);
			if (choice != 1) return;
		}
		if (version != profileVersion || !usingLoadedProfile()) return;
		JsonObject snapshot = profileExportSnapshot();
		button.setEnabled(false);
		CompletableFuture.runAsync(() -> writeExport(target, snapshot, replace)).whenComplete((ignored, error) ->
			SwingUtilities.invokeLater(() -> {
				button.setEnabled(true);
				if (error == null)
				{
					JOptionPane.showMessageDialog(this, "Exported to " + target.getFileName(),
						"Export Zones", JOptionPane.INFORMATION_MESSAGE);
				}
				else
				{
					JOptionPane.showMessageDialog(this, "Couldn't export zones to " + target.getFileName(),
						"Export Zones", JOptionPane.ERROR_MESSAGE);
				}
			}));
	}

	private JsonObject profileExportSnapshot()
	{
		JsonObject snapshot = zoneExportSnapshot();
		JsonArray base = new JsonArray();
		for (Entry entry : bundledClimates) base.add(serializeZone(entry, entry.defaultColor));
		snapshot.add(PROFILE_BASE, base);
		return snapshot;
	}

	private JsonObject zoneExportSnapshot()
	{
		JsonArray zones = new JsonArray();
		for (Entry entry : climates)
		{
			JsonObject zone = serializeZone(entry, entry.effectiveColor());
			if (!deletedBundledZones.contains(entry.key))
			{
				String name = displaySectionName(entry);
				zone.addProperty("name", name);
				if (name.equals(entry.group) && visibleSectionCounts.getOrDefault(sectionCountKey(entry), 1) <= 1)
				{
					zone.remove("group");
				}
			}
			zones.add(zone);
		}
		JsonObject snapshot = new JsonObject();
		snapshot.addProperty("formatVersion", 1);
		snapshot.add("zones", zones);
		snapshot.add(DELETED_ZONES, deletedZonesJson());
		if (savedDefaults != null)
		{
			String baseline = configManager.getConfiguration(zoneGroup, SAVED_DEFAULTS);
			if (baseline != null) snapshot.add(SAVED_DEFAULTS, gson.fromJson(baseline, JsonObject.class));
		}
		return snapshot;
	}

	private void copyZonesToClipboard()
	{
		if (!usingLoadedProfile()) return;
		try
		{
			String json = formatExport(profileExportSnapshot());
			Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(json), null);
			JOptionPane.showMessageDialog(this, "Zone JSON copied to the clipboard.",
				"Export Zones", JOptionPane.INFORMATION_MESSAGE);
		}
		catch (IllegalStateException ex)
		{
			JOptionPane.showMessageDialog(this, "The clipboard is busy. Try copying again.",
				"Export Zones", JOptionPane.ERROR_MESSAGE);
		}
	}

	private String formatExport(JsonObject snapshot)
	{
		return gson.newBuilder().setPrettyPrinting().create().toJson(snapshot);
	}

	private Filepath exportFile(Filepath directory)
	{
		String initial = "skybox-zones.json";
		while (true)
		{
			String result = JOptionPane.showInputDialog(this, "Export filename", initial);
			if (result == null) return null;
			initial = result.strip();
			try
			{
				if (initial.isEmpty() || initial.equals(".") || initial.equals("..")
					|| initial.endsWith(".") || initial.contains("/") || initial.contains("\\"))
				{
					throw new IllegalArgumentException();
				}
				String filename = initial.toLowerCase(Locale.ROOT).endsWith(".json") ? initial : initial + ".json";
				return directory.joinSegment(filename);
			}
			catch (IllegalArgumentException ex)
			{
				JOptionPane.showMessageDialog(this, "Enter a filename without folders or invalid characters.",
					"Export Zones", JOptionPane.ERROR_MESSAGE);
			}
		}
	}

	private void writeExport(Filepath target, JsonObject snapshot, boolean replace)
	{
		Filepath temporary = null;
		try
		{
			temporary = target.getParent().createTempFile("skybox-zones-", ".json");
			temporary.write(formatExport(snapshot));
			if (!replace)
			{
				temporary.moveTo(target);
				return;
			}
			try
			{
				temporary.moveTo(target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
			}
			catch (AtomicMoveNotSupportedException ex)
			{
				temporary.moveTo(target, StandardCopyOption.REPLACE_EXISTING);
			}
		}
		catch (IOException ex)
		{
			throw new CompletionException(ex);
		}
		finally
		{
			if (temporary != null)
			{
				try { temporary.deleteIfExists(); }
				catch (IOException ignored) { }
			}
		}
	}

	private void importZones(JButton button)
	{
		if (!editableProfile()) return;
		if (!usingLoadedProfile() || !button.isEnabled()) return;
		Object version = profileVersion;
		List<Filepath> selected = new Filepath.Chooser()
			.setIsOpen()
			.setAcceptsFiles()
			.setDialogTitle("Import Skybox Areas zones")
			.addExtensionFilter("JSON files", "*.json")
			.showDialog(this);
		if (selected.isEmpty() || version != profileVersion || !usingLoadedProfile()) return;
		Filepath source = selected.get(0);
		parseAndConfirmImport(button, version, () -> readImport(source));
	}

	private void importZonesFromClipboard(JButton button)
	{
		if (!editableProfile()) return;
		if (!usingLoadedProfile() || !button.isEnabled()) return;
		Object version = profileVersion;
		String json;
		try
		{
			json = (String) Toolkit.getDefaultToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor);
		}
		catch (UnsupportedFlavorException | IOException | IllegalStateException ex)
		{
			JOptionPane.showMessageDialog(this, "Copy a Skybox Areas JSON export to the clipboard first.",
				"Couldn’t Import Zones", JOptionPane.ERROR_MESSAGE);
			return;
		}
		parseAndConfirmImport(button, version, () -> {
			if (json == null || json.isBlank()) throw new IllegalArgumentException("The clipboard has no zone JSON.");
			return validateProfileImport(gson.fromJson(json, JsonObject.class));
		});
	}

	private void parseAndConfirmImport(JButton button, Object version, Supplier<ZoneImport> source)
	{
		button.setEnabled(false);
		CompletableFuture.supplyAsync(source).whenComplete((snapshot, error) ->
			SwingUtilities.invokeLater(() -> {
				button.setEnabled(true);
				if (version != profileVersion || !usingLoadedProfile() || !installed) return;
				if (error != null)
				{
					Throwable cause = error instanceof CompletionException && error.getCause() != null
						? error.getCause() : error;
					String detail = cause instanceof IllegalArgumentException ? cause.getMessage()
						: "Use a valid JSON export from Skybox Areas.";
					JOptionPane.showMessageDialog(this, detail, "Couldn’t Import Zones", JOptionPane.ERROR_MESSAGE);
					return;
				}
				confirmImport(snapshot, version);
			}));
	}

	private ZoneImport readImport(Filepath source)
	{
		try
		{
			JsonObject root;
			try (java.io.Reader reader = source.openBufferedReader())
			{
				root = gson.fromJson(reader, JsonObject.class);
			}
			return validateProfileImport(root);
		}
		catch (IOException ex)
		{
			throw new CompletionException(ex);
		}
	}

	private ZoneImport validateProfileImport(JsonObject root)
	{
		ZoneImport snapshot = validateImport(root);
		JsonArray base = root.has(PROFILE_BASE) ? root.getAsJsonArray(PROFILE_BASE).deepCopy() : new JsonArray();
		Set<String> baseIds = new HashSet<>();
		for (JsonElement item : base) validateImportZone(item.getAsJsonObject(), baseIds);
		for (Entry entry : snapshot.sections)
		{
			// A zones-only export uses its own definitions as the profile's starting point.
			if (!entry.isCustom() && baseIds.add(entry.key))
			{
				base.add(serializeZone(entry, entry.defaultColor));
			}
		}
		Set<String> sectionKeys = new HashSet<>();
		for (Entry entry : snapshot.sections) sectionKeys.add(entry.key);
		if (!sectionKeys.containsAll(baseIds))
		{
			throw new IllegalArgumentException("The profile's starting zones are missing from the export.");
		}
		snapshot.profileBase = base;
		snapshot.baseSections = readClimateGeometry(base);
		return snapshot;
	}

	private ZoneImport validateImport(JsonObject root)
	{
		if (root == null || !root.has("formatVersion") || !"1".equals(root.get("formatVersion").toString())
			|| !root.has("zones") || !root.get("zones").isJsonArray())
		{
			throw new IllegalArgumentException("This file is not a supported Skybox Areas export.");
		}
		JsonArray data = root.getAsJsonArray("zones");
		Set<String> seen = new HashSet<>();
		for (JsonElement item : data)
		{
			validateImportZone(item.getAsJsonObject(), seen);
		}

		List<Entry> zones = readClimateGeometry(data);
		Map<String, Integer> colors = new LinkedHashMap<>();
		for (Entry entry : zones)
		{
			Integer previous = colors.putIfAbsent(entry.folderKey, entry.defaultColor);
			if (previous != null && !previous.equals(entry.defaultColor))
			{
				throw new IllegalArgumentException("Conflicting colors in folder " + entry.folderName() + ".");
			}
		}
		Set<String> deleted = readDeletedZones(root.getAsJsonArray(DELETED_ZONES), zones);
		ZoneImport result = new ZoneImport(zones, colors, deleted);
		if (root.has(SAVED_DEFAULTS))
		{
			JsonObject baseline = root.getAsJsonObject(SAVED_DEFAULTS).deepCopy();
			baseline.remove(SAVED_DEFAULTS);
			result.baseline = validateImport(baseline);
			result.baselineJson = baseline;
		}
		return result;
	}

	private static void validateImportZone(JsonObject zone, Set<String> seen)
	{
		String id = zone.get("id").getAsString();
		String key = "climate_" + id;
		if (!id.matches("[A-Za-z0-9]+(?:-[A-Za-z0-9]+)*") || !seen.add(key))
		{
			throw new IllegalArgumentException("The export contains an invalid or repeated section ID.");
		}
		String name = zone.get("name").getAsString();
		if (name.isBlank() || name.length() > 120 || !zone.get("color").getAsString().matches("[0-9A-Fa-f]{6}"))
		{
			throw new IllegalArgumentException("The export contains an invalid section name or color.");
		}
		if (zone.has("group"))
		{
			String group = zone.get("group").getAsString();
			if (group.isBlank() || group.length() > 120)
			{
				throw new IllegalArgumentException("The export contains an invalid zone name.");
			}
		}
		JsonArray vertices = zone.getAsJsonArray("vertices");
		if (vertices.size() < 3 || vertices.size() > MAX_VERTICES)
		{
			throw new IllegalArgumentException("A section must contain between 3 and 256 points.");
		}
		for (JsonElement item : vertices)
		{
			JsonArray pair = item.getAsJsonArray();
			if (pair.size() != 2) throw new IllegalArgumentException("Each point needs two tile coordinates.");
			for (JsonElement coordinate : pair)
			{
				if (!coordinate.toString().matches("[0-9]{1,5}") || coordinate.getAsInt() > 16383)
				{
					throw new IllegalArgumentException("The export contains an invalid tile coordinate.");
				}
			}
		}
	}

	private void loadSavedDefaults()
	{
		savedDefaults = null;
		String json = configManager.getConfiguration(zoneGroup, SAVED_DEFAULTS);
		if (json == null) return;
		try { savedDefaults = validateImport(gson.fromJson(json, JsonObject.class)); }
		catch (RuntimeException ignored) { }
	}

	private void saveDefaults()
	{
		if (!editableProfile()) return;
		if (!usingLoadedProfile()) return;
		Object version = profileVersion;
		if (savedDefaults != null && !confirmRestore("Save Defaults", "Replace this profile’s saved restoration point?"))
		{
			return;
		}
		if (version != profileVersion || !usingLoadedProfile()) return;
		JsonObject snapshot = zoneExportSnapshot();
		snapshot.remove(SAVED_DEFAULTS);
		ZoneImport baseline;
		try
		{
			baseline = validateImport(snapshot);
		}
		catch (IllegalArgumentException ex)
		{
			JOptionPane.showMessageDialog(this, ex.getMessage(), "Couldn’t Save Defaults", JOptionPane.ERROR_MESSAGE);
			return;
		}
		configManager.setConfiguration(zoneGroup, SAVED_DEFAULTS, gson.toJson(snapshot));
		savedDefaults = baseline;
		JOptionPane.showMessageDialog(this, "Reset options now use this profile’s saved defaults.",
			"Save Defaults", JOptionPane.INFORMATION_MESSAGE);
	}

	private Entry defaultSection(String key)
	{
		Entry saved = savedDefaults == null ? null : findClimate(savedDefaults.sections, key);
		return saved != null ? saved : findClimate(bundledClimates, key);
	}

	private void applyZoneSnapshot(ZoneImport snapshot)
	{
		clearZoneConfiguration();
		for (Map.Entry<String, Integer> color : snapshot.colors.entrySet())
		{
			configManager.setConfiguration(zoneGroup, folderConfigKey(color.getKey()), String.format("%06X", color.getValue()));
		}
		for (Entry entry : bundledClimates) entry.color = entry.defaultColor;
		List<Entry> incoming = new ArrayList<>();
		for (Entry entry : snapshot.sections)
		{
			Entry replacement = withShape(entry, entry.shape);
			replacement.color = replacement.defaultColor;
			incoming.add(replacement);
		}
		deletedBundledZones = snapshot.deleted;
		setClimates(mergeWithBundled(bundledClimates, incoming));
		saveDeletedZones();
		saveClimateGeometry();
	}

	private void confirmImport(ZoneImport snapshot, Object version)
	{
		Object[] options = {"Cancel", "Import Zones"};
		int choice = JOptionPane.showOptionDialog(this,
			"Import " + snapshot.sections.size() + " sections? This replaces the current profile’s zone edits.",
			"Import Zones", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[0]);
		synchronized (configManager)
		{
			if (choice != 1 || version != profileVersion || !usingLoadedProfile()) return;
			openColorPickers.clear();
			configManager.setConfiguration(zoneGroup, PROFILE_BASE, gson.toJson(snapshot.profileBase));
			bundledClimates = List.copyOf(snapshot.baseSections);
			applyZoneSnapshot(snapshot);
			if (snapshot.baselineJson == null) configManager.unsetConfiguration(zoneGroup, SAVED_DEFAULTS);
			else configManager.setConfiguration(zoneGroup, SAVED_DEFAULTS, gson.toJson(snapshot.baselineJson));
			savedDefaults = snapshot.baseline;
		}
		clearPreview();
		refreshList();
	}

	private void clearZoneConfiguration()
	{
		for (Entry entry : climates) configManager.unsetConfiguration(zoneGroup, entry.key);
		for (String folder : folderColors.keySet()) configManager.unsetConfiguration(zoneGroup, folderConfigKey(folder));
		configManager.unsetConfiguration(zoneGroup, "climateGeometry");
		configManager.unsetConfiguration(zoneGroup, DELETED_ZONES);
	}

	private static final class ZoneImport
	{
		final List<Entry> sections;
		final Map<String, Integer> colors;
		final Set<String> deleted;
		ZoneImport baseline;
		JsonObject baselineJson;
		JsonArray profileBase;
		List<Entry> baseSections;

		ZoneImport(List<Entry> sections, Map<String, Integer> colors, Set<String> deleted)
		{
			this.sections = sections;
			this.colors = colors;
			this.deleted = deleted;
		}
	}

	private void resetRegionEdits()
	{
		if (!editableProfile()) return;
		Object version = profileVersion;
		Object[] options = deletedBundledZones.isEmpty()
			? new Object[]{"Cancel", "Reset Zones"} : new Object[]{"Cancel", "Reset Zones", "Restore Deleted"};
		int confirmation = JOptionPane.showOptionDialog(this,
			savedDefaults == null ? "Remove custom zones and restore the bundled defaults for this profile?"
				: "Replace this profile’s current zone setup with its saved defaults?",
			"Reset Zones", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[0]);
		if (version != profileVersion || !usingLoadedProfile()) return;
		if (confirmation == 2)
		{
			restoreDeletedZones();
			return;
		}
		if (confirmation != 1) return;

		openColorPickers.clear();
		if (savedDefaults == null)
		{
			clearZoneConfiguration();
			deletedBundledZones = Set.of();
			for (Entry entry : bundledClimates) entry.color = entry.defaultColor;
			setClimates(bundledClimates);
		}
		else
		{
			applyZoneSnapshot(savedDefaults);
		}
		if (current != null)
		{
			Entry replacement = findClimate(climates, current.key);
			if (replacement != null) current = replacement;
		}
		preview.set(null);
		refreshList();
		list.clearSelection();
		showPreviewBanner(false);
		updateCurrentDisplay(current);
	}

	private static boolean sameShape(Polygon a, Polygon b)
	{
		if (a.npoints != b.npoints) return false;
		for (int i = 0; i < a.npoints; i++)
		{
			if (a.xpoints[i] != b.xpoints[i] || a.ypoints[i] != b.ypoints[i]) return false;
		}
		return true;
	}

	private static Polygon polygon(List<Point> points)
	{
		Polygon polygon = new Polygon();
		for (Point point : points) polygon.addPoint(point.x, point.y);
		return polygon;
	}

	static boolean validShape(Polygon polygon)
	{
		if (polygon.npoints < 3) return false;
		int[] x = polygon.xpoints, y = polygon.ypoints;
		long area = 0;
		for (int i = 0; i < polygon.npoints; i++)
		{
			int next = (i + 1) % polygon.npoints;
			if (x[i] == x[next] && y[i] == y[next]) return false;
			area += (long) x[i] * y[next] - (long) x[next] * y[i];
			for (int j = i + 2; j < polygon.npoints; j++)
			{
				int end = (j + 1) % polygon.npoints;
				if (end == i) continue;
				if (java.awt.geom.Line2D.linesIntersect(x[i], y[i], x[next], y[next], x[j], y[j], x[end], y[end])) return false;
			}
		}
		return area != 0;
	}

	boolean isCurrent(Entry entry)
	{
		return entry == current;
	}

	private void clearPreview()
	{
		preview.set(null);
		showPreviewBanner(false);
	}

	private void showPreviewBanner(boolean visible)
	{
		previewLayout.show(previewSlot, visible ? "preview" : "zones");
	}

	private void previewZone(Entry entry)
	{
		preview.set(new PreviewState(entry, null));
		previewLabel.setText("Preview: " + entry.folderName());
		previewLabel.setToolTipText(previewLabel.getText());
		showPreviewBanner(true);
	}

	private void updatePreviewColor(Entry entry, Integer color)
	{
		preview.updateAndGet(state -> state != null && state.entry.key.equals(entry.key)
			&& state.entry.folderKey.equals(entry.folderKey)
			? new PreviewState(state.entry, color) : state);
	}

	private void replacePreviewEntry(Entry previous, Entry replacement)
	{
		preview.updateAndGet(state -> state != null && state.entry == previous
			? new PreviewState(replacement, state.color) : state);
	}

	private static final class PreviewState
	{
		final Entry entry;
		final Integer color;

		PreviewState(Entry entry, Integer color)
		{
			this.entry = entry;
			this.color = color;
		}
	}

	private static JButton emptyScrollButton()
	{
		JButton button = new JButton();
		button.setPreferredSize(new Dimension(0, 0));
		return button;
	}

	private static void styleButton(JButton button, Color background, Color foreground)
	{
		button.setOpaque(true);
		button.setBackground(background);
		button.setForeground(foreground);
		button.setFont(button.getFont().deriveFont(Font.BOLD, 11f));
		button.setMargin(new java.awt.Insets(0, 0, 0, 0));
		button.setBorder(surfaceBorder(5, 5));
	}

	void updateCurrent(Scene scene, LocalPoint local, int plane, int worldView)
	{
		boolean inMainView = worldView == scene.getWorldViewId();
		int x = scene.getBaseX() + local.getSceneX();
		int y = scene.getBaseY() + local.getSceneY();
		List<Entry> climateRegions = matchOrder;
		if (!awaitingScene && scene == lastScene && worldView == lastWorldView && climateRegions == lastClimates
			&& lastPosition != null && x == lastPosition.getX() && y == lastPosition.getY() && plane == lastPosition.getPlane())
		{
			return;
		}
		int movementLimit = inMainView ? 2 : 16;
		boolean jumped = lastPosition != null && (plane != lastPosition.getPlane()
			|| Math.abs(x - lastPosition.getX()) > movementLimit
			|| Math.abs(y - lastPosition.getY()) > movementLimit);
		if (awaitingScene || jumped || scene != lastScene) snapOnNextColor = true;
		awaitingScene = false;
		lastClimates = climateRegions;
		lastPosition = new WorldPoint(x, y, plane);
		lastScene = scene;
		lastWorldView = worldView;
		WorldPoint point = inMainView ? WorldPoint.fromLocalInstance(scene, local, plane) : lastPosition;
		lastResolvedPosition = point;
		Entry match = climateAt(climateRegions, point, null);
		cave = usesCaveSky(point, match == null ? null : match.underground);
		setCurrent(match);
	}

	static boolean usesCaveSky(WorldPoint point, Boolean classifiedUnderground)
	{
		return classifiedUnderground != null ? classifiedUnderground : WorldPoint.getMirrorPoint(point, true).getY() >= 4160;
	}

	Entry mapClimateAt(WorldPoint point, boolean surfaceAtlas)
	{
		return climateAt(matchOrder, point, surfaceAtlas);
	}

	private Entry climateAt(List<Entry> climateRegions, WorldPoint point, Boolean surfaceAtlas)
	{
		boolean undergroundLocation = surfaceAtlas == null && usesCaveSky(point, null);
		for (Entry entry : climateRegions)
		{
			if (surfaceAtlas != null && (entry.underground || entry.offMapSurface) == surfaceAtlas) continue;
			if (undergroundLocation && !entry.underground && !entry.offMapSurface) continue;
			if (entry.contains(point)) return entry;
		}
		return undergroundLocation ? climateCave : null;
	}

	void sceneLoading()
	{
		awaitingScene = true;
		blendScene = null;
		lastResolvedPosition = null;
	}

	int defaultSky()
	{
		if (!editableProfile()) return cave ? 0 : 0xADC9F8;
		Color override = cave ? config.skyCaveOverride() : config.skyOverworldOverride();
		return override == null ? 0 : override.getRGB() & 0xffffff;
	}

	void refreshDefaults()
	{
		SwingUtilities.invokeLater(() -> {
			list.repaint();
			updateCurrentDisplay(current);
		});
	}

	private void setCurrent(Entry entry)
	{
		if (current == entry) return;
		current = entry;
		preview.set(null);
		SwingUtilities.invokeLater(() -> {
			updateCurrentDisplay(entry);
			showPreviewBanner(preview.get() != null);
		});
	}

	private void updateCurrentDisplay(Entry entry)
	{
		String name = entry == null ? "Default sky" : entry.folderName();
		int color = entry == null ? defaultSky() : entry.effectiveColor();
		currentLabel.putClientProperty("html.disable", true);
		currentLabel.setText(name);
		currentLabel.setToolTipText(entry == null ? name : displaySectionName(entry) + " · " + entry.mapLayer());
		currentHex.setText(String.format("#%06X", color));
		currentSwatch.setBackground(new Color(color));
		list.repaint();
	}

	private int distanceColor(Scene scene, LocalPoint local, int plane, int worldView, int target)
	{
		int radius = Math.max(0, Math.min(16, config.colorBlendTiles()));
		if (radius == 0 || !local.isInScene()) return target;

		List<Entry> regions = matchOrder;
		Map<String, Integer> palette = folderColors;
		boolean custom = editableProfile();
		Color overworld = custom ? config.skyOverworldOverride() : null;
		Color underground = config.skyCaveOverride();
		int surfaceColor = !custom ? 0xADC9F8 : overworld == null ? 0 : overworld.getRGB() & 0xffffff;
		int caveColor = underground == null ? 0 : underground.getRGB() & 0xffffff;
		if (scene != blendScene || regions != blendClimates || palette != blendPalette || plane != blendPlane
			|| worldView != blendWorldView || custom != blendCustom || surfaceColor != blendOverworld || caveColor != blendCave)
		{
			blendScene = scene;
			blendClimates = regions;
			blendPalette = palette;
			blendPlane = plane;
			blendWorldView = worldView;
			blendCustom = custom;
			blendOverworld = surfaceColor;
			blendCave = caveColor;
			java.util.Arrays.fill(blendTiles, null);
			java.util.Arrays.fill(blendedColors, null);
			blendRadius = radius;
		}
		else if (radius != blendRadius)
		{
			java.util.Arrays.fill(blendedColors, null);
			blendRadius = radius;
		}

		double x = local.getX() / 128.0 - 0.5;
		double y = local.getY() / 128.0 - 0.5;
		int ix = (int) Math.floor(x);
		int iy = (int) Math.floor(y);
		double fx = x - ix;
		double fy = y - iy;
		BlendSample a = blendSample(ix, iy, custom);
		BlendSample b = blendSample(ix + 1, iy, custom);
		BlendSample c = blendSample(ix, iy + 1, custom);
		BlendSample d = blendSample(ix + 1, iy + 1, custom);
		double wa = (1 - fx) * (1 - fy), wb = fx * (1 - fy), wc = (1 - fx) * fy, wd = fx * fy;
		// Interpolate the sums before normalizing, including at the edges of the scene.
		double weight = a.weight * wa + b.weight * wb + c.weight * wc + d.weight * wd;
		if (weight == 0) return target;
		int red = (int) Math.round((a.red * wa + b.red * wb + c.red * wc + d.red * wd) / weight);
		int green = (int) Math.round((a.green * wa + b.green * wb + c.green * wc + d.green * wd) / weight);
		int blue = (int) Math.round((a.blue * wa + b.blue * wb + c.blue * wc + d.blue * wd) / weight);
		return (red << 16) | (green << 8) | blue;
	}

	private BlendSample blendSample(int x, int y, boolean custom)
	{
		BlendSample[] row = blendedColors[y + 1];
		if (row == null) row = blendedColors[y + 1] = new BlendSample[Constants.SCENE_SIZE + 2];
		if (row[x + 1] != null) return row[x + 1];
		int step = blendRadius > 8 ? 2 : 1;
		int firstX = Math.max(0, x - blendRadius + 1);
		int firstY = Math.max(0, y - blendRadius + 1);
		if (step == 2)
		{
			firstX += firstX & 1;
			firstY += firstY & 1;
		}
		int weight = 0, red = 0, green = 0, blue = 0;
		for (int sy = firstY; sy < Math.min(Constants.SCENE_SIZE, y + blendRadius); sy += step)
		{
			int wy = blendRadius - Math.abs(sy - y);
			for (int sx = firstX; sx < Math.min(Constants.SCENE_SIZE, x + blendRadius); sx += step)
			{
				int w = wy * (blendRadius - Math.abs(sx - x));
				int rgb = blendTile(sx, sy, custom);
				weight += w;
				red += w * (rgb >> 16 & 255);
				green += w * (rgb >> 8 & 255);
				blue += w * (rgb & 255);
			}
		}
		return row[x + 1] = new BlendSample(weight, red, green, blue);
	}

	private int blendTile(int x, int y, boolean custom)
	{
		int[] row = blendTiles[y];
		if (row == null) row = blendTiles[y] = new int[Constants.SCENE_SIZE];
		if (row[x] != 0) return row[x] & 0xffffff;
		WorldPoint point = blendWorldView == blendScene.getWorldViewId()
			? WorldPoint.fromLocalInstance(blendScene, LocalPoint.fromScene(x, y, blendScene), blendPlane)
			: WorldPoint.fromScene(blendScene, x, y, blendPlane);
		Entry entry = climateAt(blendClimates, point, null);
		int rgb;
		if (entry == null) rgb = blendOverworld;
		else if (entry == climateCave) rgb = custom ? blendCave : 0;
		else
		{
			Integer color = blendPalette.getOrDefault(entry.folderKey, entry.color);
			rgb = color == null ? blendCave : color;
		}
		// Mark cached black as distinct from an unvisited tile.
		row[x] = rgb | 0x1000000;
		return rgb;
	}

	private static final class BlendSample
	{
		final int weight, red, green, blue;

		BlendSample(int weight, int red, int green, int blue)
		{
			this.weight = weight;
			this.red = red;
			this.green = green;
			this.blue = blue;
		}
	}

	int color(int fallback, Scene scene, LocalPoint local, int plane, int worldView)
	{
		PreviewState state = preview.get();
		Entry entry = state == null ? current : state.entry;
		int target = entry == null ? fallback & 0xffffff
			: state != null && state.color != null ? state.color : entry.effectiveColor();
		long now = System.nanoTime();
		if (config.distanceBasedBlending())
		{
			target = state == null ? distanceColor(scene, local, plane, worldView, target) : target;
			snapOnNextColor = false;
			transitionFrom = transitionTarget = displayedColor = target;
			transitionStart = now;
			transitionDuration = 0;
			return target;
		}
		long duration = Math.max(0, Math.min(10, config.transitionSeconds())) * 1_000_000_000L;
		if (snapOnNextColor || duration == 0)
		{
			snapOnNextColor = false;
			transitionFrom = transitionTarget = displayedColor = target;
			transitionDuration = duration;
			transitionStart = now;
			return target;
		}
		if (transitionStart == 0)
		{
			displayedColor = fallback & 0xffffff;
			transitionFrom = displayedColor;
			transitionTarget = target;
			transitionDuration = duration;
			transitionStart = now;
		}
		else if (target != transitionTarget || duration != transitionDuration)
		{
			displayedColor = SkyColorMath.blend(transitionFrom, transitionTarget, now - transitionStart, transitionDuration);
			transitionFrom = displayedColor;
			transitionTarget = target;
			transitionDuration = duration;
			transitionStart = now;
		}
		return displayedColor = SkyColorMath.blend(transitionFrom, transitionTarget, now - transitionStart, transitionDuration);
	}

	private void refreshList()
	{
		AreaRow selected = list.getSelectedValue();
		String query = search.getText().strip().toLowerCase(Locale.ROOT);
		Map<String, List<Entry>> folders = new LinkedHashMap<>();
		for (Entry entry : editableSections)
		{
			if (entry.underground != caveSelected()) continue;
			folders.computeIfAbsent(entry.folderKey, key -> new ArrayList<>()).add(entry);
		}
		listModel.clear();
		for (List<Entry> sections : folders.values())
		{
			Entry first = sections.get(0);
			boolean folderMatches = first.folderKey.contains(query);
			boolean sectionMatches = sections.stream().anyMatch(entry -> entry.name.toLowerCase(Locale.ROOT).contains(query));
			if (!folderMatches && !sectionMatches) continue;
			boolean expanded = query.isEmpty() ? expandedFolders.contains(first.folderKey)
				: !collapsedSearchFolders.contains(first.folderKey);
			String nameFromDefaults = sections.stream().filter(entry -> !entry.isCustom())
				.findFirst().orElse(first).folderName();
			if (sections.size() == 1)
			{
				listModel.addElement(new AreaRow(first, nameFromDefaults, false, false, 1));
				continue;
			}
			listModel.addElement(new AreaRow(first, nameFromDefaults, false, expanded, sections.size()));
			if (!expanded) continue;
			Map<String, Integer> names = new LinkedHashMap<>();
			for (Entry section : sections) names.merge(section.name, 1, Integer::sum);
			Map<String, Integer> seen = new LinkedHashMap<>();
			for (Entry section : sections)
			{
				if (!folderMatches && !section.name.toLowerCase(Locale.ROOT).contains(query)) continue;
				String name = section.name.replace('_', ' ');
				if (names.get(section.name) > 1) name += " " + seen.merge(section.name, 1, Integer::sum);
				listModel.addElement(new AreaRow(section, name, true, false, 1));
			}
		}
		listLayout.show(listPanel, listModel.isEmpty() ? "empty" : "zones");
		if (selected != null) selectRow(selected.entry, selected.folder);
	}

	private Entry selectedEntry()
	{
		AreaRow row = list.getSelectedValue();
		return row == null ? current : row.entry;
	}

	private void selectRow(Entry entry, boolean folder)
	{
		for (int i = 0; i < listModel.size(); i++)
		{
			AreaRow row = listModel.get(i);
			if (row.folder == folder && (folder ? row.entry.folderKey.equals(entry.folderKey)
				: row.entry.key.equals(entry.key)))
			{
				list.setSelectedIndex(i);
				list.ensureIndexIsVisible(i);
				return;
			}
		}
	}

	private static final class AreaRow
	{
		final Entry entry;
		final boolean folder;
		final boolean subzone;
		final String label;
		final boolean expanded;
		final int count;

		AreaRow(Entry entry, String label, boolean subzone, boolean expanded, int count)
		{
			this.entry = entry;
			this.folder = count > 1;
			this.subzone = subzone;
			this.label = label;
			this.expanded = expanded;
			this.count = count;
		}
	}

	private void chooseZoneLocation()
	{
		if (!editableProfile()) return;
		Object version = profileVersion;
		Object[] options = {"Current Location", "Map Location", "Cancel"};
		int choice = JOptionPane.showOptionDialog(this,
			"Center the zone on your character or the open world map.",
			"New Zone", JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, options, options[0]);
		if (version != profileVersion || !usingLoadedProfile()) return;
		if (choice == 0)
		{
			if (lastResolvedPosition == null)
			{
				JOptionPane.showMessageDialog(this, "Log in to place a zone at your current location.");
				return;
			}
			editBoundary(null, null);
		}
		else if (choice == 1)
		{
			clientThread.invoke(() -> {
				ZonePlacement placement = readMapPlacement();
				SwingUtilities.invokeLater(() -> {
					if (version != profileVersion || !installed || !usingLoadedProfile()) return;
					if (placement == null)
					{
						JOptionPane.showMessageDialog(this, "Open the world map and pan to the desired center, then choose Map Location.");
						return;
					}
					editBoundary(null, null, placement);
				});
			});
		}
	}

	private ZonePlacement readMapPlacement()
	{
		Widget widget = client.getWidget(InterfaceID.Worldmap.MAP_CONTAINER);
		WorldMap map = client.getWorldMap();
		if (widget == null || widget.isHidden() || map == null) return null;
		net.runelite.api.Point center = map.getWorldMapPosition();
		if (center == null) return null;

		WorldPoint point = new WorldPoint(center.getX(), center.getY(), client.getPlane());
		boolean surface = SkyRegionMapOverlay.isSurfaceAtlas(map);
		Entry matched = mapClimateAt(point, surface);
		boolean caveMap = !surface && (matched == null || matched.underground);
		return new ZonePlacement(point, caveMap, !surface && !caveMap);
	}

	BoundaryDraft boundaryDraft()
	{
		return boundaryDraft;
	}

	static final class BoundaryDraft
	{
		final Polygon shape;
		final boolean surfaceAtlas;

		BoundaryDraft(Polygon shape, boolean surfaceAtlas)
		{
			this.shape = shape;
			this.surfaceAtlas = surfaceAtlas;
		}
	}

	private static final class ZonePlacement
	{
		final WorldPoint center;
		final boolean underground;
		final boolean instance;

		ZonePlacement(WorldPoint center, boolean underground, boolean instance)
		{
			this.center = center;
			this.underground = underground;
			this.instance = instance;
		}
	}

	private void editBoundary(Entry entry, Entry parent)
	{
		WorldPoint location = lastResolvedPosition;
		Entry currentZone = current;
		boolean instance = currentZone != null && currentZone.offMapSurface;
		editBoundary(entry, parent, new ZonePlacement(location, location == null ? caveSelected() : cave, instance));
	}

	private void editBoundary(Entry entry, Entry parent, ZonePlacement placement)
	{
		if (!editableProfile()) return;
		if ((entry != null && !isActiveSection(entry)) || !usingLoadedProfile()) return;
		Object version = profileVersion;
		boolean creating = entry == null;
		boolean custom = creating || entry.isCustom();
		Entry template = creating ? parent : entry;
		boolean underground = template != null ? template.underground : placement.underground;
		JTextField name = new JTextField(creating ? "" : displaySectionName(entry), 24);
		javax.swing.JComboBox<String> mapLayer = new javax.swing.JComboBox<>(new String[]{"World map", "Instance map"});
		if (template == null ? placement.instance : template.offMapSurface) mapLayer.setSelectedIndex(1);
		javax.swing.JTextArea coordinates = new javax.swing.JTextArea(12, 24);
		Polygon initial = creating ? startingBoundary(placement.center) : entry.shape;
		for (int i = 0; i < initial.npoints; i++)
		{
			coordinates.append(initial.xpoints[i] + ", " + initial.ypoints[i] + "\n");
		}
		List<Object> fields = new ArrayList<>();
		if (custom)
		{
			fields.add(parent != null || (!creating && entry.group != null) ? "Subzone name" : "Zone name");
			fields.add(name);
			if (!underground)
			{
				fields.add("Map layer");
				fields.add(mapLayer);
			}
		}
		if (creating)
		{
			ZoneBoundaryPreview previewPanel = new ZoneBoundaryPreview(placement.center);
			fields.add(previewPanel);
			if (placement.center != null)
			{
				fields.add("Center: " + placement.center.getX() + ", " + placement.center.getY());
			}
			Runnable updatePreview = () -> {
				Polygon shape = null;
				try { shape = parseBoundary(coordinates.getText()); }
				catch (IllegalArgumentException ignored) { }
				previewPanel.setBoundary(shape);
				if (version == profileVersion && installed)
				{
					boundaryDraft = shape == null ? null
						: new BoundaryDraft(shape, !underground && mapLayer.getSelectedIndex() == 0);
				}
			};
			coordinates.getDocument().addDocumentListener(new DocumentListener()
			{
				@Override public void insertUpdate(DocumentEvent event) { updatePreview.run(); }
				@Override public void removeUpdate(DocumentEvent event) { updatePreview.run(); }
				@Override public void changedUpdate(DocumentEvent event) { updatePreview.run(); }
			});
			mapLayer.addActionListener(e -> updatePreview.run());
			updatePreview.run();
		}
		fields.add("Enter one world X, Y pair per line, in boundary order.");
		fields.add(new JScrollPane(coordinates));
		String title = parent != null ? "Add subzone to " + parent.folderName()
			: creating ? "New " + (underground ? "cave" : "overworld") + " zone" : "Boundary for " + displaySectionName(entry);
		try
		{
			while (JOptionPane.showConfirmDialog(this, fields.toArray(), title,
				JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION)
			{
				if (version != profileVersion || !usingLoadedProfile()) return;
				String label = name.getText().strip();
				if (custom && (label.isEmpty() || label.length() > 80))
				{
					JOptionPane.showMessageDialog(this, "Enter a zone name between 1 and 80 characters.");
					continue;
				}
				Polygon shape;
				try
				{
					shape = parseBoundary(coordinates.getText());
				}
				catch (IllegalArgumentException ex)
				{
					JOptionPane.showMessageDialog(this,
						"Use 3 to 256 valid world coordinate pairs forming a polygon with no crossed edges.",
						"Invalid boundary", JOptionPane.ERROR_MESSAGE);
					continue;
				}
				if (creating)
				{
					Color fallback = underground ? config.skyCaveOverride() : config.skyOverworldOverride();
					Entry zone = new Entry(label, null, fallback == null ? Color.BLACK : fallback, underground,
						parent == null ? null : parent.folderName(), "climate_" + uniqueCustomId(label));
					zone.shape = shape;
					zone.offMapSurface = !underground && mapLayer.getSelectedIndex() == 1;
					boolean existingFolder = folderColors.containsKey(zone.folderKey);
					category.setSelectedIndex(underground ? 1 : 0);
					saveBoundary(null, zone);
					boundaryDraft = null;
					if (!existingFolder) edit(zone);
				}
				else if (custom)
				{
					Entry replacement = withBoundary(entry, label, shape);
					replacement.offMapSurface = !underground && mapLayer.getSelectedIndex() == 1;
					saveBoundary(entry, replacement);
				}
				else
				{
					replaceShape(entry, shape);
				}
				return;
			}
		}
		finally
		{
			if (creating) boundaryDraft = null;
		}
	}

	private String uniqueCustomId(String name)
	{
		String base = CUSTOM_ID_PREFIX + name.toLowerCase(java.util.Locale.ROOT)
			.replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
		if (base.equals(CUSTOM_ID_PREFIX)) base += "zone";
		Set<String> existing = new HashSet<>();
		for (Entry entry : climates) existing.add(entry.key.substring("climate_".length()));
		String id = base;
		for (int suffix = 1; existing.contains(id); suffix++) id = base + "-" + suffix;
		return id;
	}
	private boolean usingLoadedProfile()
	{
		return loadedProfileId != null && loadedProfileId.equals(activeProfileId());
	}

	private static Polygon startingBoundary(WorldPoint point)
	{
		if (point == null) return new Polygon();
		int size = 16;
		int lastOrigin = 16383 - size;
		int left = Math.max(0, Math.min(lastOrigin, point.getX() - size / 2));
		int bottom = Math.max(0, Math.min(lastOrigin, point.getY() - size / 2));
		int right = left + size;
		int top = bottom + size;
		return new Polygon(new int[]{left, right, right, left}, new int[]{bottom, bottom, top, top}, 4);
	}

	private static Polygon parseBoundary(String text)
	{
		Polygon shape = new Polygon();
		for (String line : text.split("\\R"))
		{
			if (line.isBlank()) continue;
			String[] pair = line.trim().split("\\s*,\\s*", -1);
			if (pair.length != 2) throw new IllegalArgumentException();
			int x = Integer.parseInt(pair[0]);
			int y = Integer.parseInt(pair[1]);
			if (x < 0 || x > 16383 || y < 0 || y > 16383 || shape.npoints == MAX_VERTICES)
			{
				throw new IllegalArgumentException();
			}
			shape.addPoint(x, y);
		}
		if (!validShape(shape)) throw new IllegalArgumentException();
		return shape;
	}

	private void edit(Entry entry)
	{
		if (!editableProfile()) return;
		Long profileId = loadedProfileId;
		Object version = profileVersion;
		if (entry == null || !isActiveSection(entry) || profileId == null || !profileId.equals(activeProfileId())) return;
		RuneliteColorPicker picker = colorPickerManager.create(this, new Color(entry.effectiveColor()),
			"Sky color: " + entry.folderName(), false);
		openColorPickers.put(entry.folderKey, picker);
		previewZone(entry);
		picker.setOnColorChange(color -> {
			if (version == profileVersion && openColorPickers.get(entry.folderKey) == picker)
			{
				updatePreviewColor(entry, color.getRGB() & 0xffffff);
			}
		});
		picker.setOnClose(color -> {
			int selectedColor = color.getRGB() & 0xffffff;
			// RuneLite uses this monitor when it replaces the active configuration.
			synchronized (configManager)
			{
				if (!openColorPickers.remove(entry.folderKey, picker)) return;
				if (!profileId.equals(activeProfileId()) || version != profileVersion) return;
				Entry edited = findClimate(climates, entry.key);
				if (edited == null || !isActiveSection(edited) || !edited.folderKey.equals(entry.folderKey)) return;
				configManager.setConfiguration(zoneGroup, folderConfigKey(entry.folderKey), String.format("%06X", selectedColor));
				updateFolderColors(climates);
			}
			updatePreviewColor(entry, null);
			updateCurrentDisplay(current);
		});
		picker.setLocationRelativeTo(this);
		picker.setVisible(true);
	}

	void editPriority(Entry entry)
	{
		if (!editableProfile()) return;
		Object version = profileVersion;
		if (!SwingUtilities.isEventDispatchThread())
		{
			SwingUtilities.invokeLater(() -> {
				if (version == profileVersion) editPriority(entry);
			});
			return;
		}
		if (!usingLoadedProfile() || !isActiveSection(entry)) return;
		javax.swing.JSpinner number = new javax.swing.JSpinner(new javax.swing.SpinnerNumberModel(
			entry.priority, Integer.MIN_VALUE, Integer.MAX_VALUE, 1));
		Object[] fields = {"Priority for " + displaySectionName(entry), "Higher values take precedence in overlaps.",
			"Default: " + entry.defaultPriority(), number};
		while (JOptionPane.showConfirmDialog(this, fields, "Set Priority",
			JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION)
		{
			if (version != profileVersion || !usingLoadedProfile() || !isActiveSection(entry)) return;
			try
			{
				number.commitEdit();
			}
			catch (java.text.ParseException ex)
			{
				JOptionPane.showMessageDialog(this, "Enter a whole number.", "Invalid priority", JOptionPane.ERROR_MESSAGE);
				continue;
			}
			int priority = (Integer) number.getValue();
			if (priority == entry.priority) return;

			List<Entry> updated = new ArrayList<>(climates);
			Entry replacement = withShape(entry, entry.shape);
			replacement.priority = priority;
			updated.set(updated.indexOf(entry), replacement);
			replacePreviewEntry(entry, replacement);
			setClimates(updated);
			saveClimateGeometry();
			refreshList();
			return;
		}
	}

	private void renameFolder(Entry entry)
	{
		if (!editableProfile()) return;
		Object version = profileVersion;
		if (!usingLoadedProfile() || !isActiveSection(entry)) return;
		String name = requestZoneName("Rename Folder", entry.folderName());
		if (name == null || version != profileVersion || !usingLoadedProfile() || !isActiveSection(entry)) return;
		String newKey = name.replace('_', ' ').strip().toLowerCase(Locale.ROOT);
		if (newKey.isEmpty()) return;
		if (!entry.folderKey.equals(newKey) && climates.stream().anyMatch(section -> section.folderKey.equals(newKey)))
		{
			JOptionPane.showMessageDialog(this, "A zone already uses that name.", "Rename Folder", JOptionPane.WARNING_MESSAGE);
			return;
		}
		int color = entry.effectiveColor();
		List<Entry> updated = new ArrayList<>(climates);
		for (int i = 0; i < updated.size(); i++)
		{
			Entry section = updated.get(i);
			if (section.folderKey.equals(entry.folderKey))
			{
				String oldFolder = section.folderName();
				String oldSection = section.name.replace('_', ' ');
				String newSection = section.name;
				if (oldSection.equalsIgnoreCase(oldFolder)) newSection = name;
				else if (startsWithZoneName(oldSection, oldFolder)) newSection = name + oldSection.substring(oldFolder.length());
				updated.set(i, copySection(section, newSection, name, section.shape));
			}
		}
		if (!entry.folderKey.equals(newKey))
		{
			openColorPickers.remove(entry.folderKey);
			configManager.unsetConfiguration(zoneGroup, folderConfigKey(entry.folderKey));
			configManager.setConfiguration(zoneGroup, folderConfigKey(newKey), String.format("%06X", color));
			if (expandedFolders.remove(entry.folderKey)) expandedFolders.add(newKey);
		}
		setClimates(updated);
		saveClimateGeometry();
		clearPreview();
		refreshList();
		Entry renamed = findClimate(climates, entry.key);
		if (renamed != null) selectRow(renamed, false);
	}

	private void renameSubzone(Entry entry)
	{
		if (!editableProfile()) return;
		Object version = profileVersion;
		if (!usingLoadedProfile() || !isActiveSection(entry)) return;
		String name = requestZoneName("Rename Subzone", entry.name);
		if (name == null || version != profileVersion || !usingLoadedProfile() || !isActiveSection(entry)) return;
		List<Entry> updated = new ArrayList<>(climates);
		String group = entry.group == null ? entry.folderName() : entry.group;
		updated.set(updated.indexOf(entry), copySection(entry, name, group, entry.shape));
		setClimates(updated);
		saveClimateGeometry();
		clearPreview();
		refreshList();
		Entry renamed = findClimate(climates, entry.key);
		if (renamed != null) selectRow(renamed, false);
	}

	private String requestZoneName(String title, String original)
	{
		Object input = JOptionPane.showInputDialog(this, "Name", title, JOptionPane.PLAIN_MESSAGE,
			null, null, original);
		if (input == null) return null;
		String name = input.toString().strip();
		if (name.replace('_', ' ').isBlank() || name.length() > 80)
		{
			JOptionPane.showMessageDialog(this, "Enter a name between 1 and 80 characters.", title, JOptionPane.ERROR_MESSAGE);
			return null;
		}
		return name;
	}

	private void resetFolderColor(Entry entry)
	{
		if (!editableProfile()) return;
		if (!usingLoadedProfile() || !isActiveSection(entry)) return;
		Object version = profileVersion;
		if (!confirmRestore("Reset Color", "Restore the default color for " + entry.folderName() + "?")
			|| version != profileVersion || !usingLoadedProfile() || !isActiveSection(entry)) return;
		synchronized (configManager)
		{
			if (version != profileVersion || !usingLoadedProfile() || !isActiveSection(entry)) return;
			openColorPickers.remove(entry.folderKey);
			Integer color = savedDefaults == null ? null : savedDefaults.colors.get(entry.folderKey);
			if (color == null)
			{
				Entry original = bundledClimates.stream().filter(section -> section.folderKey.equals(entry.folderKey))
					.findFirst().orElseGet(() -> defaultSection(entry.key));
				color = original == null ? entry.defaultColor : original.defaultColor;
			}
			configManager.setConfiguration(zoneGroup, folderConfigKey(entry.folderKey), String.format("%06X", color));
			for (Entry section : climates)
			{
				if (!section.folderKey.equals(entry.folderKey)) continue;
				configManager.unsetConfiguration(zoneGroup, section.key);
				section.color = section.defaultColor;
			}
			updateFolderColors(climates);
		}
		preview.updateAndGet(state -> state != null && state.entry.folderKey.equals(entry.folderKey)
			? new PreviewState(state.entry, null) : null);
		showPreviewBanner(preview.get() != null);
		updateCurrentDisplay(current);
	}

	private boolean isActiveSection(Entry entry)
	{
		return climates.contains(entry) && !deletedBundledZones.contains(entry.key);
	}

	private void restoreBoundary(Entry entry)
	{
		if (!editableProfile()) return;
		if (!isActiveSection(entry) || !usingLoadedProfile()) return;
		Entry bundled = defaultSection(entry.key);
		if (bundled == null || sameShape(entry.shape, bundled.shape)) return;
		Object version = profileVersion;
		if (!confirmRestore("Restore Boundary", "Replace the edited boundary for " + displaySectionName(entry) + " with its saved or bundled default?")
			|| version != profileVersion || !usingLoadedProfile() || !isActiveSection(entry)) return;
		replaceShape(entry, bundled.shape);
		clearPreview();
	}

	private boolean confirmRestore(String title, String message)
	{
		Object[] options = {"Cancel", title};
		return JOptionPane.showOptionDialog(this, message, title, JOptionPane.DEFAULT_OPTION,
			JOptionPane.WARNING_MESSAGE, null, options, options[0]) == 1;
	}

	void deleteZone(Entry entry, boolean folder)
	{
		if (!editableProfile()) return;
		Object version = profileVersion;
		if (!SwingUtilities.isEventDispatchThread())
		{
			SwingUtilities.invokeLater(() -> {
				if (version == profileVersion) deleteZone(entry, folder);
			});
			return;
		}
		if (!usingLoadedProfile() || !isActiveSection(entry)) return;
		List<Entry> targets = new ArrayList<>();
		for (Entry section : climates)
		{
			if (deletedBundledZones.contains(section.key)) continue;
			boolean sameFolder = section.underground == entry.underground && section.folderKey.equals(entry.folderKey);
			if (section == entry || folder && sameFolder) targets.add(section);
		}
		boolean includesDefault = targets.stream().anyMatch(section -> !section.isCustom());
		boolean includesCustom = targets.stream().anyMatch(Entry::isCustom);
		String name = folder ? entry.folderName() : displaySectionName(entry);
		String message = "Delete " + name + (folder ? " and its sections in this category?" : "?");
		if (includesDefault) message += "\nDefault sections can be recovered from Reset Zones or a zone’s menu.";
		if (includesCustom) message += "\nCustom sections will be removed from this profile.";
		Object[] options = {"Cancel", "Delete"};
		int choice = JOptionPane.showOptionDialog(this, message, "Delete Zone", JOptionPane.DEFAULT_OPTION,
			JOptionPane.WARNING_MESSAGE, null, options, options[0]);
		if (choice != 1 || version != profileVersion || !usingLoadedProfile() || !isActiveSection(entry)) return;

		Set<String> deleted = new HashSet<>(deletedBundledZones);
		List<Entry> remaining = new ArrayList<>(climates);
		for (Entry section : targets)
		{
			if (!remaining.contains(section)) continue;
			if (section.isCustom())
			{
				remaining.remove(section);
				configManager.unsetConfiguration(zoneGroup, section.key);
			}
			else deleted.add(section.key);
		}
		removeEmptyFolderColor(remaining, entry.folderKey);
		deletedBundledZones = Set.copyOf(deleted);
		setClimates(remaining);
		saveDeletedZones();
		saveClimateGeometry();
		clearPreview();
		refreshList();
	}

	private void restoreDeletedZones()
	{
		if (!editableProfile()) return;
		if (!usingLoadedProfile()) return;
		List<Entry> choices = new ArrayList<>();
		for (Entry section : climates)
		{
			if (deletedBundledZones.contains(section.key))
			{
				choices.add(section);
			}
		}
		if (choices.isEmpty())
		{
			JOptionPane.showMessageDialog(this, "There are no deleted default zones in this profile.");
			return;
		}

		Object version = profileVersion;
		String[] labels = choices.stream().map(section -> section.name + " · " + section.mapLayer()
			+ " · " + section.shape.xpoints[0] + ", " + section.shape.ypoints[0]).toArray(String[]::new);
		JList<String> picker = new JList<>(labels);
		picker.setVisibleRowCount(Math.min(9, labels.length));
		picker.getAccessibleContext().setAccessibleName("Deleted default zones");
		picker.setSelectedIndex(0);
		Object[] fields = {"Select the default zones to restore. Ctrl-click selects multiple zones.",
			new JScrollPane(picker)};
		if (JOptionPane.showConfirmDialog(this, fields, "Restore Deleted Zones",
			JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION
			|| version != profileVersion || !usingLoadedProfile()) return;

		Set<String> deleted = new HashSet<>(deletedBundledZones);
		for (int index : picker.getSelectedIndices())
		{
			deleted.remove(choices.get(index).key);
		}
		deletedBundledZones = Set.copyOf(deleted);
		setClimates(climates);
		saveDeletedZones();
		refreshList();
	}

	private void removeEmptyFolderColor(List<Entry> sections, String folderKey)
	{
		if (sections.stream().noneMatch(section -> section.folderKey.equals(folderKey)))
		{
			configManager.unsetConfiguration(zoneGroup, folderConfigKey(folderKey));
		}
	}

	private Entry findClimate(List<Entry> entries, String key)
	{
		if (key == null) return null;
		for (Entry candidate : entries)
		{
			if (key.equals(candidate.key)) return candidate;
		}
		return null;
	}

	final class Entry
	{
		final String name, key, group, folderKey;
		final boolean underground;
		final Integer defaultColor;
		volatile Integer color;
		volatile Polygon shape;
		boolean offMapSurface;
		int priority;

		int defaultPriority()
		{
			return isCustom() ? 1 : 0;
		}

		boolean isCustom()
		{
			return key.startsWith("climate_" + CUSTOM_ID_PREFIX);
		}

		boolean contains(WorldPoint point)
		{
			return shape.contains(point.getX(), point.getY());
		}

		Entry(String name, Color color, Color explicitDefault, boolean underground, String group, String key)
		{
			this.name = name;
			this.underground = underground;
			this.group = group;
			folderKey = folderName().strip().toLowerCase(Locale.ROOT);
			defaultColor = SkyColorMath.defaultColor(color == null ? null : color.getRGB() & 0xffffff,
				explicitDefault == null ? null : explicitDefault.getRGB() & 0xffffff);
			this.key = key;
			priority = defaultPriority();
			reloadColor();
		}

		private void reloadColor()
		{
			String saved = editableProfile() ? configManager.getConfiguration(zoneGroup, key) : null;
			Integer value = defaultColor;
			try { if (saved != null) value = Integer.parseInt(saved, 16) & 0xffffff; }
			catch (NumberFormatException ignored) { }
			this.color = value;
		}

		int effectiveColor()
		{
			if (this == climateCave)
			{
				if (!editableProfile()) return 0;
				Color fallback = config.skyCaveOverride();
				return fallback == null ? 0 : fallback.getRGB() & 0xffffff;
			}
			Integer value = folderColors.getOrDefault(folderKey, color);
			if (value != null) return value;
			Color fallback = config.skyCaveOverride();
			return fallback == null ? 0 : fallback.getRGB() & 0xffffff;
		}

		String folderName()
		{
			return (group == null ? name : group).replace('_', ' ');
		}

		String mapLayer()
		{
			return underground ? "Dungeon map" : offMapSurface ? "Instance map" : "World map";
		}

	}

	private final class AreaRenderer extends DefaultListCellRenderer
	{
		private final JPanel panel = new JPanel(new BorderLayout(6, 0));
		private final JLabel chevron = new JLabel("", JLabel.CENTER);
		private final JLabel title = new JLabel();
		private final JLabel count = new JLabel("", JLabel.RIGHT);
		private final JLabel swatch = new JLabel();
		private final JPanel metadata = new JPanel(new BorderLayout(1, 0));

		AreaRenderer()
		{
			chevron.setPreferredSize(new Dimension(CHEVRON_WIDTH, 1));
			chevron.setFont(chevron.getFont().deriveFont(Font.BOLD, 13f));
			chevron.setForeground(TEXT);
			count.setPreferredSize(new Dimension(21, 1));
			count.setFont(count.getFont().deriveFont(10f));
			count.setForeground(MUTED);
			title.putClientProperty("html.disable", true);
			panel.add(title, BorderLayout.CENTER);

			swatch.setOpaque(true);
			swatch.setBorder(BorderFactory.createLineBorder(BORDER));
			JPanel swatchSlot = new JPanel(new GridLayout(1, 1));
			swatchSlot.setOpaque(false);
			swatchSlot.setPreferredSize(new Dimension(27, 1));
			swatchSlot.setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 0));
			swatchSlot.add(swatch);
			panel.add(swatchSlot, BorderLayout.WEST);

			metadata.setOpaque(false);
			metadata.add(count, BorderLayout.CENTER);
			metadata.add(chevron, BorderLayout.EAST);
			panel.add(metadata, BorderLayout.EAST);
		}

		@Override
		public Component getListCellRendererComponent(JList<?> owner, Object value, int index,
			boolean selected, boolean focus)
		{
			AreaRow row = (AreaRow) value;
			Entry active = current;
			boolean activeRow = active != null && (row.folder ? active.folderKey.equals(row.entry.folderKey)
				: active.key.equals(row.entry.key));
			panel.setBackground(selected ? SELECTION : row.subzone ? BACKGROUND : SURFACE);
			panel.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, BACKGROUND));
			swatch.setBorder(BorderFactory.createLineBorder(activeRow ? ACCENT : BORDER));
			swatch.setBackground(new Color(row.entry.effectiveColor()));
			title.setText(row.label);
			title.setBorder(BorderFactory.createEmptyBorder(0, row.subzone ? 8 : 0, 2, 2));
			title.setForeground(activeRow ? ACCENT : row.subzone && !selected ? MUTED : TEXT);
			title.setFont(title.getFont().deriveFont(row.subzone ? Font.PLAIN : Font.BOLD, 11f));
			metadata.setVisible(row.folder);
			chevron.setText(row.expanded ? "▾" : "▸");
			count.setText(Integer.toString(row.count));
			return panel;
		}
	}
}

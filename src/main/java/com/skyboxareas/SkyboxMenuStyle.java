package com.skyboxareas;

import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.JSeparator;
import javax.swing.plaf.basic.BasicMenuItemUI;
import javax.swing.plaf.basic.BasicMenuUI;
import javax.swing.plaf.basic.BasicPopupMenuSeparatorUI;
import javax.swing.plaf.basic.BasicPopupMenuUI;
import javax.swing.plaf.basic.BasicRadioButtonMenuItemUI;

final class SkyboxMenuStyle
{
	private static final Color BACKGROUND = new Color(37, 40, 46);
	private static final Color TEXT = new Color(239, 242, 248);
	private static final Color DISABLED_TEXT = new Color(145, 150, 160);
	private static final Color SELECTED = new Color(53, 70, 97);
	private static final Color BORDER = new Color(58, 64, 74);

	private SkyboxMenuStyle() { }

	static void apply(JPopupMenu menu)
	{
		menu.setUI(new BasicPopupMenuUI());
		menu.setOpaque(true);
		menu.setBackground(BACKGROUND);
		menu.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createLineBorder(BORDER), BorderFactory.createEmptyBorder(2, 0, 2, 0)));
		for (Component child : menu.getComponents())
		{
			if (child instanceof JMenu)
			{
				JMenu submenu = (JMenu) child;
				submenu.setUI(new BasicMenuUI()
				{
					@Override protected void installDefaults()
					{
						super.installDefaults();
						selectionBackground = SELECTED;
						selectionForeground = TEXT;
						disabledForeground = DISABLED_TEXT;
						arrowIcon = new Indicator(true);
					}
				});
				styleItem(submenu);
				apply(submenu.getPopupMenu());
			}
			else if (child instanceof JMenuItem)
			{
				JMenuItem item = (JMenuItem) child;
				if (item instanceof JRadioButtonMenuItem)
				{
					item.setUI(new BasicRadioButtonMenuItemUI()
					{
						@Override protected void installDefaults()
						{
							super.installDefaults();
							selectionBackground = SELECTED;
							selectionForeground = TEXT;
							disabledForeground = DISABLED_TEXT;
							checkIcon = new Indicator(false);
						}
					});
				}
				else
				{
					item.setUI(new BasicMenuItemUI()
					{
						@Override protected void installDefaults()
						{
							super.installDefaults();
							selectionBackground = SELECTED;
							selectionForeground = TEXT;
							disabledForeground = DISABLED_TEXT;
						}
					});
				}
				styleItem(item);
			}
			else if (child instanceof JSeparator)
			{
				JSeparator separator = (JSeparator) child;
				separator.setUI(new BasicPopupMenuSeparatorUI());
				separator.setForeground(BORDER);
				separator.setBackground(BACKGROUND);
			}
		}
	}

	private static void styleItem(JMenuItem item)
	{
		item.setOpaque(true);
		item.setBackground(BACKGROUND);
		item.setForeground(TEXT);
		item.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
	}

	private static final class Indicator implements Icon
	{
		private final boolean arrow;

		Indicator(boolean arrow)
		{
			this.arrow = arrow;
		}

		@Override public int getIconWidth() { return 10; }
		@Override public int getIconHeight() { return 10; }

		@Override
		public void paintIcon(Component component, Graphics graphics, int x, int y)
		{
			graphics.setColor(component.isEnabled() ? TEXT : DISABLED_TEXT);
			if (arrow)
			{
				graphics.drawLine(x + 3, y + 2, x + 6, y + 5);
				graphics.drawLine(x + 6, y + 5, x + 3, y + 8);
			}
			else if (((JRadioButtonMenuItem) component).isSelected())
			{
				graphics.fillOval(x + 2, y + 2, 6, 6);
			}
		}
	}
}

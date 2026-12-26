package unlucky.utility.client.util;

import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import unlucky.utility.client.ui.Theme;

/** Compact, optional readout and depth-tested edges for the current placement only. */
public final class GhostFeedback {
	static final int BLOCKED = 0xFFFF6464;
	static final int BREAKS = 0xFFFFAB54;
	private String title;
	private List<String> rows;
	private int color;

	boolean visible() { return title != null; }

	public void clear() {
		title = null;
	}

	public void show(String title, int color, List<String> rows) {
		this.title = title;
		this.rows = rows;
		this.color = color;
	}

	public void render(GuiGraphicsExtractor g) {
		if (title == null) return;
		int w = Render2D.width(title);
		for (String row : rows) w = Math.max(w, Render2D.width(row));
		w = Math.min(w + 10, g.guiWidth() / 2 - 16);
		int h = 8 + 11 * (1 + rows.size());
		int gap = Math.clamp(g.guiHeight() / 5, 32, 64);
		int x = Math.min(g.guiWidth() - w - 4, g.guiWidth() / 2 + gap);
		int y = Math.max(3, g.guiHeight() / 2 - h / 2);
		Render2D.rect(g, x, y, w, h, ColorUtil.withAlpha(Theme.window, 175));
		Render2D.rect(g, x, y, 1, h, color);
		g.enableScissor(x, y, x + w - 2, y + h);
		Render2D.textNoShadow(g, title, x + 5, y + 5, ColorUtil.lerp(color, Theme.text, 0.55f));
		for (String row : rows) {
			y += 11;
			Render2D.textNoShadow(g, row, x + 5, y + 5, Theme.text);
		}
		g.disableScissor();
	}

	static void outline(PoseStack stack, SubmitNodeCollector collector, AABB area, int color) {
		Vec3 camera = Minecraft.getInstance().gameRenderer.mainCamera().position();
		// A first-person outline around the camera would span the entire screen.
		if (area.contains(camera)) return;
		VoxelShape box = Shapes.create(area.inflate(0.003).move(camera.scale(-1)));
		collector.submitCustomGeometry(stack, RenderTypes.lines(), (pose, consumer) ->
				box.forAllEdges((x, y, z, endX, endY, endZ) -> {
					float dx = (float) Math.signum(endX - x);
					float dy = (float) Math.signum(endY - y);
					float dz = (float) Math.signum(endZ - z);
					consumer.addVertex(pose, (float) x, (float) y, (float) z).setColor(color)
							.setNormal(pose, dx, dy, dz).setLineWidth(1.5f);
					consumer.addVertex(pose, (float) endX, (float) endY, (float) endZ).setColor(color)
							.setNormal(pose, dx, dy, dz).setLineWidth(1.5f);
				}));
	}
}

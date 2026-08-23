package com.chestatlas.client.render;

import com.chestatlas.client.event.ChestGeometry;
import com.chestatlas.waypoint.WaypointManager;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
//? if <1.21.9 {
/*import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
*///?} else if <1.21.10 {
//?} else if <26.1 {
/*import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
*///?} else {
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.renderer.rendertype.RenderTypes;
//?}
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Renders the active waypoint two ways: a thin translucent vertical beam (visible from far away
 * / through fog) and a pulsing box hugging the exact target block (or both halves of a double
 * chest). The box is what disambiguates the correct container among several stacked or
 * tightly-packed ones — the beam alone only marks an (x, z) column, which is ambiguous when
 * multiple containers share it at different heights. Both are occluded by terrain like normal
 * world objects — deliberately not X-ray.
 *
 * <p>Not rendered on Minecraft 1.21.9: Fabric API dropped its simple WorldRenderEvents hook on
 * that one version in favor of a much heavier FabricRenderPipeline/FabricRenderState API, so the
 * world-space beam/box is skipped there rather than taking on that rewrite. The HUD direction
 * overlay ({@link WaypointHudOverlay}) still works fine on every version.
 */
public final class WaypointBeamRenderer {
	private static final double HALF_WIDTH = 0.08;
	private static final double BEAM_HEIGHT = 60.0;
	private static final double HIGHLIGHT_MARGIN = 0.03;

	private final WaypointManager waypointManager;

	public WaypointBeamRenderer(WaypointManager waypointManager) {
		this.waypointManager = waypointManager;
	}

	public void register() {
		//? if <1.21.9 {
		/*WorldRenderEvents.AFTER_TRANSLUCENT.register(this::render);
		*///?} else if <1.21.10 {
		//?} else if <26.1 {
		/*WorldRenderEvents.BEFORE_TRANSLUCENT.register(this::render);
		*///?} else
		LevelRenderEvents.COLLECT_SUBMITS.register(this::render);
	}

	//? if <1.21.9 {
	/*private void render(WorldRenderContext context) {
	if (!waypointManager.isActive()) {
		return;
	}
	Player player = Minecraft.getInstance().player;
	if (player == null) {
		return;
	}
	String currentDimension = player.level().dimension().location().toString();
	if (!waypointManager.isSameDimension(currentDimension)) {
		return;
	}

	Vec3 camera = context.camera().getPosition();
	PoseStack poseStack = context.matrixStack();
	poseStack.pushPose();
	poseStack.translate(-camera.x, -camera.y, -camera.z);

	MultiBufferSource consumers = context.consumers();

	double x = waypointManager.x();
	double yBase = waypointManager.y();
	double z = waypointManager.z();
	AABB beam = new AABB(x - HALF_WIDTH, yBase, z - HALF_WIDTH, x + HALF_WIDTH, yBase + BEAM_HEIGHT, z + HALF_WIDTH);
	int beamColor = ARGB.colorFromFloat(0.55f, 1.0f, 0.85f, 0.25f);
	drawBeamSides(poseStack.last(), consumers.getBuffer(RenderType.debugQuads()), beam, beamColor);

	AABB highlight = targetHighlightBox(player.level());
	int highlightColor = ARGB.colorFromFloat(highlightAlpha(), 1.0f, 0.82f, 0.15f);
	drawBox(poseStack.last(), consumers.getBuffer(RenderType.debugQuads()), highlight, highlightColor);

	poseStack.popPose();
	}
	*///?} else if <1.21.10 {
	//?} else if <26.1 {
	/*private void render(WorldRenderContext context) {
	if (!waypointManager.isActive()) {
		return;
	}
	Player player = Minecraft.getInstance().player;
	if (player == null) {
		return;
	}
	String currentDimension = player.level().dimension().location().toString();
	if (!waypointManager.isSameDimension(currentDimension)) {
		return;
	}

	Vec3 camera = context.gameRenderer().getMainCamera().getPosition();
	PoseStack poseStack = context.matrices();
	poseStack.pushPose();
	poseStack.translate(-camera.x, -camera.y, -camera.z);

	MultiBufferSource consumers = context.consumers();

	double x = waypointManager.x();
	double yBase = waypointManager.y();
	double z = waypointManager.z();
	AABB beam = new AABB(x - HALF_WIDTH, yBase, z - HALF_WIDTH, x + HALF_WIDTH, yBase + BEAM_HEIGHT, z + HALF_WIDTH);
	int beamColor = ARGB.colorFromFloat(0.55f, 1.0f, 0.85f, 0.25f);
	drawBeamSides(poseStack.last(), consumers.getBuffer(RenderType.debugQuads()), beam, beamColor);

	AABB highlight = targetHighlightBox(player.level());
	int highlightColor = ARGB.colorFromFloat(highlightAlpha(), 1.0f, 0.82f, 0.15f);
	drawBox(poseStack.last(), consumers.getBuffer(RenderType.debugQuads()), highlight, highlightColor);

	poseStack.popPose();
	}
	*///?} else {
	private void render(LevelRenderContext context) {
		if (!waypointManager.isActive()) {
			return;
		}
		Player player = Minecraft.getInstance().player;
		if (player == null) {
			return;
		}
		String currentDimension = player.level().dimension().identifier().toString();
		if (!waypointManager.isSameDimension(currentDimension)) {
			return;
		}

		Vec3 camera = context.levelState().cameraRenderState.pos;
		PoseStack poseStack = context.poseStack();
		poseStack.pushPose();
		poseStack.translate(-camera.x, -camera.y, -camera.z);

		double x = waypointManager.x();
		double yBase = waypointManager.y();
		double z = waypointManager.z();
		AABB beam = new AABB(x - HALF_WIDTH, yBase, z - HALF_WIDTH, x + HALF_WIDTH, yBase + BEAM_HEIGHT, z + HALF_WIDTH);
		int beamColor = ARGB.colorFromFloat(0.55f, 1.0f, 0.85f, 0.25f);

		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.debugQuads(),
			(pose, buffer) -> drawBeamSides(pose, buffer, beam, beamColor));

		AABB highlight = targetHighlightBox(player.level());
		int highlightColor = ARGB.colorFromFloat(highlightAlpha(), 1.0f, 0.82f, 0.15f);
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.debugQuads(),
			(pose, buffer) -> drawBox(pose, buffer, highlight, highlightColor));

		poseStack.popPose();
	}
	//?}

	/** @return a box hugging the target block, expanded to cover both halves if it's a double chest. */
	private AABB targetHighlightBox(Level level) {
		BlockPos target = new BlockPos(waypointManager.blockX(), waypointManager.blockY(), waypointManager.blockZ());
		BlockState state = level.getBlockState(target);
		BlockPos other = ChestGeometry.otherHalf(state, target);

		int minX = target.getX(), maxX = target.getX();
		int minY = target.getY(), maxY = target.getY();
		int minZ = target.getZ(), maxZ = target.getZ();
		if (other != null) {
			minX = Math.min(minX, other.getX());
			maxX = Math.max(maxX, other.getX());
			minY = Math.min(minY, other.getY());
			maxY = Math.max(maxY, other.getY());
			minZ = Math.min(minZ, other.getZ());
			maxZ = Math.max(maxZ, other.getZ());
		}
		return new AABB(minX - HIGHLIGHT_MARGIN, minY - HIGHLIGHT_MARGIN, minZ - HIGHLIGHT_MARGIN,
			maxX + 1 + HIGHLIGHT_MARGIN, maxY + 1 + HIGHLIGHT_MARGIN, maxZ + 1 + HIGHLIGHT_MARGIN);
	}

	/** Slow sine pulse between a dim and a bright alpha so the highlight draws the eye without being obnoxious. */
	private static float highlightAlpha() {
		double t = System.currentTimeMillis() / 400.0;
		return (float) (0.35 + 0.25 * Math.sin(t));
	}

	private static void drawBeamSides(PoseStack.Pose pose, VertexConsumer buffer, AABB box, int color) {
		// Front
		buffer.addVertex(pose, (float) box.minX, (float) box.minY, (float) box.minZ).setColor(color);
		buffer.addVertex(pose, (float) box.maxX, (float) box.minY, (float) box.minZ).setColor(color);
		buffer.addVertex(pose, (float) box.maxX, (float) box.maxY, (float) box.minZ).setColor(color);
		buffer.addVertex(pose, (float) box.minX, (float) box.maxY, (float) box.minZ).setColor(color);
		// Back
		buffer.addVertex(pose, (float) box.maxX, (float) box.minY, (float) box.maxZ).setColor(color);
		buffer.addVertex(pose, (float) box.minX, (float) box.minY, (float) box.maxZ).setColor(color);
		buffer.addVertex(pose, (float) box.minX, (float) box.maxY, (float) box.maxZ).setColor(color);
		buffer.addVertex(pose, (float) box.maxX, (float) box.maxY, (float) box.maxZ).setColor(color);
		// Left
		buffer.addVertex(pose, (float) box.minX, (float) box.minY, (float) box.maxZ).setColor(color);
		buffer.addVertex(pose, (float) box.minX, (float) box.minY, (float) box.minZ).setColor(color);
		buffer.addVertex(pose, (float) box.minX, (float) box.maxY, (float) box.minZ).setColor(color);
		buffer.addVertex(pose, (float) box.minX, (float) box.maxY, (float) box.maxZ).setColor(color);
		// Right
		buffer.addVertex(pose, (float) box.maxX, (float) box.minY, (float) box.minZ).setColor(color);
		buffer.addVertex(pose, (float) box.maxX, (float) box.minY, (float) box.maxZ).setColor(color);
		buffer.addVertex(pose, (float) box.maxX, (float) box.maxY, (float) box.maxZ).setColor(color);
		buffer.addVertex(pose, (float) box.maxX, (float) box.maxY, (float) box.minZ).setColor(color);
	}

	/** Full six-face box, used for the target highlight (unlike the beam, this needs a visible top/bottom). */
	private static void drawBox(PoseStack.Pose pose, VertexConsumer buffer, AABB box, int color) {
		drawBeamSides(pose, buffer, box, color);
		// Top
		buffer.addVertex(pose, (float) box.minX, (float) box.maxY, (float) box.minZ).setColor(color);
		buffer.addVertex(pose, (float) box.maxX, (float) box.maxY, (float) box.minZ).setColor(color);
		buffer.addVertex(pose, (float) box.maxX, (float) box.maxY, (float) box.maxZ).setColor(color);
		buffer.addVertex(pose, (float) box.minX, (float) box.maxY, (float) box.maxZ).setColor(color);
		// Bottom
		buffer.addVertex(pose, (float) box.minX, (float) box.minY, (float) box.maxZ).setColor(color);
		buffer.addVertex(pose, (float) box.maxX, (float) box.minY, (float) box.maxZ).setColor(color);
		buffer.addVertex(pose, (float) box.maxX, (float) box.minY, (float) box.minZ).setColor(color);
		buffer.addVertex(pose, (float) box.minX, (float) box.minY, (float) box.minZ).setColor(color);
	}
}

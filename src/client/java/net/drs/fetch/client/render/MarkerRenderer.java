package net.drs.fetch.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.drs.fetch.Fetch;
import net.drs.fetch.client.FetchClientConfig;
import net.drs.fetch.client.source.ObservedContainerTracker;
import net.drs.fetch.data.ContainerIndex;
import net.drs.fetch.data.ContainerSourceType;
import net.drs.fetch.query.ContainerMatch;
import net.drs.fetch.query.MarkerMode;
import net.drs.fetch.query.MarkerStyle;
import net.drs.fetch.query.QueryEngine;
import net.drs.fetch.query.SearchState;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gizmos.GizmoProperties;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

import java.util.List;
import java.util.Objects;

/**
 * Renders world container markers in constant screen space (PNG ! or Item Icon) or 3D outline.
 */
public final class MarkerRenderer {
	public static final Identifier EXCLAMATION_TEX = Fetch.id("textures/gui/exclamation.png");
	private static final int WHITE = 0xFFFFFFFF;
	private static final long STALE_THRESHOLD_MS = 10 * 60 * 1000L;
	private static final double ICON_3D_RANGE = 12.0;

	private final ContainerIndex index;
	private final SearchState searchState;
	private final FetchClientConfig config;
	private List<ContainerMatch> cachedMatches = List.of();

	public MarkerRenderer(ContainerIndex index, SearchState searchState, FetchClientConfig config) {
		this.index = Objects.requireNonNull(index, "index");
		this.searchState = Objects.requireNonNull(searchState, "searchState");
		this.config = Objects.requireNonNull(config, "config");
	}

	public void register() {
		LevelExtractionEvents.END_EXTRACTION.register(context -> {
			if (!searchState.markersEnabled() || !searchState.hasSelection()) {
				cachedMatches = List.of();
				return;
			}
			Minecraft mc = Minecraft.getInstance();
			if (mc.player == null || context.level() == null) {
				cachedMatches = List.of();
				return;
			}

			Identifier dimension = context.level().dimension().identifier();
			BlockPos origin = mc.player.blockPosition();
			MarkerMode mode = config.markerMode;

			List<ContainerMatch> matches = QueryEngine.findMatches(
					index,
					searchState.selectedItemIds(),
					searchState.selectedTargets(),
					dimension,
					origin,
					mode,
					config.maxDistance,
					config.maxMarkers
			);
			this.cachedMatches = matches;

			if (config.markerStyle != MarkerStyle.OUTLINE || matches.isEmpty()) {
				return;
			}

			int maxCount = maxCount(matches, mode);
			for (ContainerMatch match : matches) {
				float alpha = computeAlpha(match, mode, maxCount);
				boolean stale = isStale(match);
				if (stale) {
					alpha *= 0.55f;
				}
				int color = withAlpha(WHITE, alpha);
				int fillColor = withAlpha(WHITE, alpha * 0.15f);
				AABB bounds = ObservedContainerTracker.getMarkerBounds(context.level(), match.record().key().pos());
				GizmoProperties props = Gizmos.cuboid(bounds, GizmoStyle.strokeAndFill(color, stale ? 1.5f : 2.5f, fillColor));
				if (config.seeThroughWalls) {
					props.setAlwaysOnTop();
				}
			}
		});

		LevelRenderEvents.COLLECT_SUBMITS.register(context -> {
			if (!searchState.markersEnabled() || !searchState.hasSelection()
					|| config.markerStyle != MarkerStyle.ICON || cachedMatches.isEmpty()) {
				return;
			}
			Minecraft mc = Minecraft.getInstance();
			if (mc.level == null) {
				return;
			}
			Vec3 camPos = context.levelState().cameraRenderState.pos;
			long nowMillis = System.currentTimeMillis();
			double time = nowMillis * 0.0025;
			float spinAngle = (float) (nowMillis * 0.002);
			PoseStack poseStack = context.poseStack();
			ItemStackRenderState itemState = new ItemStackRenderState();

			for (ContainerMatch match : cachedMatches) {
				BlockPos pos = match.record().key().pos();
				Vec3 center = ObservedContainerTracker.getMarkerCenter(mc.level, pos);
				double bob = config.bobbingAnimation ? Math.sin(time + pos.getX() * 0.3 + pos.getZ() * 0.3) * 0.1 : 0.0;
				Vec3 worldPos = center.add(0.0, 0.75 + bob, 0.0);
				Vec3 toTarget = worldPos.subtract(camPos);
				double dist = toTarget.length();
				if (dist < 0.05 || dist > ICON_3D_RANGE || isOccluded(mc, camPos, center, pos)) {
					continue;
				}

				List<Identifier> matchedIds = List.copyOf(match.matchedCounts().keySet());
				int cycleIdx = (int) ((nowMillis / 1200L) % Math.max(1, matchedIds.size()));
				Item item = BuiltInRegistries.ITEM.getValue(matchedIds.get(cycleIdx));
				ItemStack stack = new ItemStack(item);
				if (stack.isEmpty()) {
					continue;
				}
				mc.getItemModelResolver().updateForTopItem(
						itemState, stack, ItemDisplayContext.GROUND, mc.level, null, 0
				);

				float scale = (float) Math.max(0.65, dist * 0.12);

				poseStack.pushPose();
				poseStack.translate(toTarget.x, toTarget.y, toTarget.z);
				if (config.spinAnimation) {
					poseStack.mulPose(new org.joml.Matrix4f().rotateY(spinAngle));
				}
				poseStack.scale(scale, scale, scale);
				itemState.submit(poseStack, context.submitNodeCollector(), 0x00F000F0, OverlayTexture.NO_OVERLAY, 0);
				poseStack.popPose();
			}
		});
	}

	public void renderScreenMarkers(Minecraft mc, GuiGraphicsExtractor graphics) {
		if (!searchState.markersEnabled() || !searchState.hasSelection() || config.markerStyle == MarkerStyle.OUTLINE) {
			return;
		}
		if (cachedMatches.isEmpty() || mc.level == null || mc.player == null) {
			return;
		}

		Camera camera = mc.gameRenderer.mainCamera();
		Vec3 camPos = camera.position();
		Vector3fc forward = camera.forwardVector();
		Vector3fc up = camera.upVector();
		Vector3fc left = camera.leftVector();

		int guiW = graphics.guiWidth();
		int guiH = graphics.guiHeight();
		if (guiW <= 0 || guiH <= 0) {
			return;
		}

		double fovRad = Math.toRadians(mc.options.fov().get());
		double tanHalfFov = Math.tan(fovRad * 0.5);
		double aspect = (double) guiW / (double) guiH;

		MarkerMode mode = config.markerMode;
		int maxCount = maxCount(cachedMatches, mode);
		long nowMillis = System.currentTimeMillis();
		double time = nowMillis * 0.0025;
		float spinScale = (float) Math.cos(nowMillis * 0.003);

		for (ContainerMatch match : cachedMatches) {
			BlockPos pos = match.record().key().pos();
			Vec3 center = ObservedContainerTracker.getMarkerCenter(mc.level, pos);
			boolean occluded = isOccluded(mc, camPos, center, pos);
			if (!config.seeThroughWalls && occluded) {
				continue;
			}

			double bob = config.bobbingAnimation ? Math.sin(time + pos.getX() * 0.3 + pos.getZ() * 0.3) * 0.1 : 0.0;
			Vec3 worldPos = center.add(0.0, 0.75 + bob, 0.0);

			if (config.markerStyle == MarkerStyle.ICON && !occluded && worldPos.distanceTo(camPos) <= ICON_3D_RANGE) {
				// Close and visible: rendered in true 3D via COLLECT_SUBMITS.
				continue;
			}

			double dx = worldPos.x - camPos.x;
			double dy = worldPos.y - camPos.y;
			double dz = worldPos.z - camPos.z;

			double z = dx * forward.x() + dy * forward.y() + dz * forward.z();
			if (z <= 0.1) {
				continue;
			}
			double x = -(dx * left.x() + dy * left.y() + dz * left.z());
			double y = dx * up.x() + dy * up.y() + dz * up.z();

			double ndcX = x / (z * tanHalfFov * aspect);
			double ndcY = y / (z * tanHalfFov);

			float sx = (float) ((ndcX + 1.0) * 0.5 * guiW);
			float sy = (float) ((1.0 - ndcY) * 0.5 * guiH);
			if (sx < -32.0f || sx > guiW + 32.0f || sy < -32.0f || sy > guiH + 32.0f) {
				continue;
			}

			float alpha = computeAlpha(match, mode, maxCount);
			if (config.staleDimming && isStale(match)) {
				alpha *= 0.55f;
			}
			int color = withAlpha(WHITE, alpha);

			int size = config.markerSize;
			graphics.pose().pushMatrix();
			graphics.pose().translate(sx, sy);
			graphics.blit(GuiPipeline.TEXTURED, EXCLAMATION_TEX, -size / 2, -size / 2, 0.0f, 0.0f, size, size, 16, 16, 16, 16, color);
			graphics.pose().popMatrix();
		}
	}

	private static boolean isOccluded(Minecraft mc, Vec3 camPos, Vec3 target, BlockPos targetPos) {
		var hit = mc.level.clip(new ClipContext(camPos, target, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
		if (hit.getType() == HitResult.Type.MISS) {
			return false;
		}
		return !ObservedContainerTracker.canonicalizePos(mc.level, hit.getBlockPos()).equals(targetPos);
	}

	private static int maxCount(List<ContainerMatch> matches, MarkerMode mode) {
		int max = 1;
		if (mode == MarkerMode.QUANTITY) {
			for (ContainerMatch match : matches) {
				if (match.totalMatchedCount() > max) {
					max = match.totalMatchedCount();
				}
			}
		}
		return max;
	}

	private static boolean isStale(ContainerMatch match) {
		return match.record().source() == ContainerSourceType.OBSERVED
				&& (System.currentTimeMillis() - match.record().lastSeenMillis()) > STALE_THRESHOLD_MS;
	}

	private float computeAlpha(ContainerMatch match, MarkerMode mode, int maxCount) {
		if (mode == MarkerMode.QUANTITY) {
			float ratio = (float) match.totalMatchedCount() / Math.max(1, maxCount);
			return 0.5f + 0.5f * ratio;
		}
		double dist = Math.sqrt(match.distanceSq());
		float ratio = 1.0f - (float) Math.min(1.0, dist / Math.max(1, config.maxDistance));
		return 0.5f + 0.5f * ratio;
	}

	private static int withAlpha(int argb, float alpha) {
		int a = Math.max(50, Math.min(255, Math.round(alpha * 255.0f)));
		return (a << 24) | (argb & 0x00FFFFFF);
	}
}

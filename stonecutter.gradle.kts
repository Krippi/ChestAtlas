plugins {
	id("dev.kikugie.stonecutter")
}

stonecutter active "26.2.x"

// See https://stonecutter.kikugie.dev/wiki/config/params
stonecutter parameters {
	swaps["mod_version"] = "\"${property("mod.version")}\";"
	swaps["minecraft"] = "\"${node.metadata.version}\";"
	constants["release"] = false
	dependencies["fapi"] = node.project.property("deps.fabric_api") as String

	// Blanket renames for the pre-26.1 API generation (classic GuiGraphics/render()
	// rendering pipeline, WorldRenderEvents, KeyBindingHelper, etc). Structural
	// differences that aren't simple renames are handled with //? if blocks instead.
	replacements {
		string(current.parsed < "26.1") {
			replace("GuiGraphicsExtractor", "GuiGraphics")
			replace("afterExtract", "afterRender")
			replace("nonEmptyItemCopyStream", "nonEmptyStream")
			replace("dimension().identifier()", "dimension().location()")
			replace("client.keymapping.v1", "client.keybinding.v1")
			replace("KeyMappingHelper", "KeyBindingHelper")
			replace("registerKeyMapping", "registerKeyBinding")
			replace("net.minecraft.client.renderer.rendertype.RenderTypes", "net.minecraft.client.renderer.RenderType")
			replace("RenderTypes.debugQuads", "RenderType.debugQuads")
			replace("setScreenAndShow", "setScreen")
			// Identifier is the 26.1+ name; ResourceLocation is used before that.
			replace("Identifier", "ResourceLocation")
			// GuiGraphics' short-named drawing methods are the 26.x rework; older versions
			// use their classic, longer names.
			replace("graphics.text(", "graphics.drawString(")
			replace("graphics.centeredText(", "graphics.drawCenteredString(")
			replace("graphics.item(", "graphics.renderItem(")
		}

		// Further back (<1.21.9): GuiGraphics.pose() is still the classic 3D PoseStack
		// (pushPose/popPose, 3-arg translate/scale) rather than the 2D Matrix3x2fStack used
		// from 1.21.9 onwards, and tooltips/keybind categories predate their newer APIs too.
		string(current.parsed < "1.21.9") {
			replace("graphics.setTooltipForNextFrame(", "graphics.renderTooltip(")
			replace("graphics.setComponentTooltipForNextFrame(", "graphics.renderComponentTooltip(")
			replace("TagParser.parseCompoundFully", "TagParser.parseTag")
		}

		// Further back still (<1.21.2): ARGB was FastColor.ARGB32, and the defaulted
		// registries' by-id lookup was named get(...) rather than getValue(...).
		string(current.parsed < "1.21.2") {
			replace("net.minecraft.util.ARGB;", "net.minecraft.util.FastColor;")
			replace("ARGB.colorFromFloat", "FastColor.ARGB32.colorFromFloat")
			replace("BuiltInRegistries.BLOCK.getValue(", "BuiltInRegistries.BLOCK.get(")
			replace("BuiltInRegistries.ITEM.getValue(", "BuiltInRegistries.ITEM.get(")
		}
	}
}

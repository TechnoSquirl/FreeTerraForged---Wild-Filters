package etcodehome.freeterraforged.data.worldgen.preset.settings;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

public class FlowSettings {

    // member settings
    public boolean flowParticles;
    public boolean boatFlowDynamics;
    public boolean navigableWaterfalls;
    /** The current carries swimmers, animals and dropped items too. */
    public boolean swimmerFlowDynamics = true;

    // serialization handlers for codec
    private boolean serializeFlowParticles() { return this.flowParticles; }
    private boolean serializeBoatFlowDynamics() { return this.boatFlowDynamics; }
    private boolean serializeNavigableWaterfalls() { return this.navigableWaterfalls; }

    // Codec for writing to disk
    public static final Codec<FlowSettings> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.BOOL.fieldOf("flowParticles").orElse(true).forGetter(FlowSettings::serializeFlowParticles),
            Codec.BOOL.fieldOf("boatFlowDynamics").orElse(true).forGetter(FlowSettings::serializeBoatFlowDynamics),
            Codec.BOOL.fieldOf("navigableWaterfalls").orElse(true).forGetter(FlowSettings::serializeNavigableWaterfalls),
            Codec.BOOL.optionalFieldOf("swimmerFlowDynamics", true).forGetter(FlowSettings::enableSwimmerFlowDynamics)
    ).apply(instance, FlowSettings::new));

    // default constructor
    public FlowSettings() {
        this(true, true, true);
    }

    // value constructor
    public FlowSettings(boolean flowParticles, boolean boatFlowDynamics, boolean navigableWaterfalls) {
        this.flowParticles = flowParticles;
        this.boatFlowDynamics = boatFlowDynamics;
        this.navigableWaterfalls = navigableWaterfalls;
    }

    public FlowSettings(boolean flowParticles, boolean boatFlowDynamics, boolean navigableWaterfalls, boolean swimmerFlowDynamics) {
        this(flowParticles, boatFlowDynamics, navigableWaterfalls);
        this.swimmerFlowDynamics = swimmerFlowDynamics;
    }

    // explicit default constructor used by presets
    public static FlowSettings makeDefault() {
        return new FlowSettings(true, true, true);
    }

    // Allow settings duplication
    public FlowSettings copy() {
        return new FlowSettings(
            this.flowParticles,
            this.boatFlowDynamics,
            this.navigableWaterfalls,
            this.swimmerFlowDynamics
        );
    }

    public boolean enableFlowParticles() { return this.flowParticles; }
    public boolean enableBoatFlowDynamics() { return this.boatFlowDynamics; }
    public boolean enableNavigableWaterfalls() { return this.navigableWaterfalls; }
    public boolean enableSwimmerFlowDynamics() { return this.swimmerFlowDynamics; }
}

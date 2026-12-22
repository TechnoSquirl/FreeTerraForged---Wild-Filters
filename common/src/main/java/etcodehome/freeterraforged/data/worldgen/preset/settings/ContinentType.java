package etcodehome.freeterraforged.data.worldgen.preset.settings;

import com.mojang.serialization.Codec;

import etcodehome.freeterraforged.world.worldgen.GeneratorContext;
import etcodehome.freeterraforged.world.worldgen.cell.continent.Continent;
import etcodehome.freeterraforged.world.worldgen.cell.continent.advanced.AdvancedContinentGenerator;
import etcodehome.freeterraforged.world.worldgen.cell.continent.uplift.UpliftContinentGenerator;
import etcodehome.freeterraforged.world.worldgen.util.Seed;
import net.minecraft.util.StringRepresentable;

public enum ContinentType implements StringRepresentable {
    MULTI_IMPROVED {
        
    	@Override
        public AdvancedContinentGenerator create(Seed seed, GeneratorContext context) {
            return new AdvancedContinentGenerator(seed, context);
        }
    },
    UPLIFT {

        @Override
        public UpliftContinentGenerator create(Seed seed, GeneratorContext context) {
            return new UpliftContinentGenerator(seed, context);
        }
    };
	
	public static final Codec<ContinentType> CODEC = StringRepresentable.fromEnum(ContinentType::values);
	/** As settings name it: the plain continents (MULTI, SINGLE) are gone, as in the owner's FTF since 1.0.0046; what names one of them, or none we know, is Uplift. */
	public static final Codec<ContinentType> LENIENT_CODEC = Codec.STRING.xmap(name -> MULTI_IMPROVED.name().equals(name) ? MULTI_IMPROVED : UPLIFT, ContinentType::getSerializedName);
    
    public abstract Continent create(Seed seed, GeneratorContext context);

    @Override
	public String getSerializedName() {
		return this.name();
	}
}

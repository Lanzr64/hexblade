package com.lanzr.hexblade.recipe;

import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import com.lanzr.hexblade.HexBlade;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.Level;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

public final class MediaAlchemyRecipe implements Recipe<Container> {
    public static final int MAX_INPUTS = 25;
    public static final ResourceLocation ID = new ResourceLocation(HexBlade.ID, "media_alchemy");
    private static final DeferredRegister<RecipeType<?>> TYPES =
            DeferredRegister.create(ForgeRegistries.RECIPE_TYPES, HexBlade.ID);
    private static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS =
            DeferredRegister.create(ForgeRegistries.RECIPE_SERIALIZERS, HexBlade.ID);
    public static final RegistryObject<RecipeType<MediaAlchemyRecipe>> TYPE =
            TYPES.register(ID.getPath(), () -> RecipeType.simple(ID));
    private static final RegistryObject<Serializer> SERIALIZER = SERIALIZERS.register(ID.getPath(), Serializer::new);

    public static void register(IEventBus bus) {
        TYPES.register(bus);
        SERIALIZERS.register(bus);
    }

    private final ResourceLocation id;
    private final List<ItemStack> inputs;
    private final Map<Item, Integer> required = new HashMap<>();
    private final int dust;
    private final ItemStack result;
    @Nullable private final EntityType<?> entityResult;

    MediaAlchemyRecipe(ResourceLocation id, List<ItemStack> inputs, int dust, ItemStack result) {
        this(id, inputs, dust, result, null);
    }

    private MediaAlchemyRecipe(ResourceLocation id, List<ItemStack> inputs, int dust, ItemStack result,
                               @Nullable EntityType<?> entityResult) {
        if (inputs.isEmpty() || inputs.size() > MAX_INPUTS || dust <= 0) {
            throw new JsonSyntaxException("Invalid media alchemy recipe " + id);
        }
        if (entityResult == null ? result.isEmpty() || result.getCount() > result.getMaxStackSize()
                : !result.isEmpty() || !entityResult.canSummon()) {
            throw new JsonSyntaxException("Invalid media alchemy output in " + id);
        }
        this.id = id;
        this.inputs = List.copyOf(inputs);
        this.dust = dust;
        this.result = result;
        this.entityResult = entityResult;
        for (ItemStack stack : inputs) {
            if (stack.isEmpty() || stack.getCount() > stack.getMaxStackSize())
                throw new JsonSyntaxException("Invalid input stack in " + id);
            required.merge(stack.getItem(), stack.getCount(), Integer::sum);
        }
    }

    // Keep satisfied types in the map so surplus stacks are allowed, but unrelated items are not.
    public int[] consumption(List<ItemStack> stacks) {
        Map<Item, Integer> needed = new HashMap<>(required);
        int[] take = new int[stacks.size()];
        for (int i = 0; i < stacks.size(); i++) {
            ItemStack stack = stacks.get(i);
            if (stack.isEmpty()) continue;
            Integer left = needed.get(stack.getItem());
            if (left == null) return null;
            take[i] = Math.min(left, stack.getCount());
            needed.put(stack.getItem(), left - take[i]);
        }
        return needed.values().stream().allMatch(n -> n == 0) ? take : null;
    }

    public List<ItemStack> inputs() { return inputs; }
    public int dust() { return dust; }
    @Nullable public EntityType<?> entityResult() { return entityResult; }
    @Override public ResourceLocation getId() { return id; }
    @Override public RecipeSerializer<?> getSerializer() { return SERIALIZER.get(); }
    @Override public RecipeType<?> getType() { return TYPE.get(); }
    @Override public boolean isSpecial() { return true; }
    @Override public boolean canCraftInDimensions(int width, int height) { return false; }
    @Override public ItemStack getResultItem(RegistryAccess registry) { return result.copy(); }
    @Override public ItemStack assemble(Container container, RegistryAccess registry) { return result.copy(); }

    @Override public boolean matches(Container container, Level level) {
        return consumption(IntStream.range(0, container.getContainerSize()).mapToObj(container::getItem).toList()) != null;
    }

    @Override public NonNullList<Ingredient> getIngredients() {
        NonNullList<Ingredient> ingredients = NonNullList.create();
        inputs.forEach(stack -> ingredients.add(Ingredient.of(stack)));
        return ingredients;
    }

    public static final class Serializer implements RecipeSerializer<MediaAlchemyRecipe> {
        private static EntityType<?> entityType(ResourceLocation id) {
            return BuiltInRegistries.ENTITY_TYPE.getOptional(id)
                    .orElseThrow(() -> new JsonSyntaxException("Unknown media alchemy entity " + id));
        }

        @Override public MediaAlchemyRecipe fromJson(ResourceLocation id, JsonObject json) {
            List<ItemStack> inputs = new ArrayList<>();
            for (var entry : GsonHelper.getAsJsonArray(json, "ingredients"))
                inputs.add(ShapedRecipe.itemStackFromJson(entry.getAsJsonObject()));
            int dust = GsonHelper.getAsInt(json, "dust");
            JsonObject result = GsonHelper.getAsJsonObject(json, "result");
            if (result.has("entity")) {
                if (result.has("item") || result.has("count"))
                    throw new JsonSyntaxException("Entity output cannot include item or count in " + id);
                var type = entityType(new ResourceLocation(GsonHelper.getAsString(result, "entity")));
                return new MediaAlchemyRecipe(id, inputs, dust, ItemStack.EMPTY, type);
            }
            return new MediaAlchemyRecipe(id, inputs, dust, ShapedRecipe.itemStackFromJson(result));
        }

        @Override public MediaAlchemyRecipe fromNetwork(ResourceLocation id, FriendlyByteBuf buf) {
            var inputs = buf.readList(FriendlyByteBuf::readItem);
            int dust = buf.readVarInt();
            ItemStack result = buf.readItem();
            // Item outputs are never empty, so only entity outputs carry an extra type ID.
            EntityType<?> type = result.isEmpty() ? entityType(buf.readResourceLocation()) : null;
            return new MediaAlchemyRecipe(id, inputs, dust, result, type);
        }

        @Override public void toNetwork(FriendlyByteBuf buf, MediaAlchemyRecipe recipe) {
            buf.writeCollection(recipe.inputs, FriendlyByteBuf::writeItem);
            buf.writeVarInt(recipe.dust);
            buf.writeItem(recipe.result);
            if (recipe.entityResult != null)
                buf.writeResourceLocation(BuiltInRegistries.ENTITY_TYPE.getKey(recipe.entityResult));
        }
    }
}

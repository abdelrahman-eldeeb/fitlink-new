package com.example.fitlink.nutrition.service;

import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.nutrition.dto.GroceryDtos.GroceryListRequestResponse;
import com.example.fitlink.nutrition.dto.GroceryDtos.GroceryListResponse;
import com.example.fitlink.nutrition.dto.GroceryDtos.GroceryTemplateResponse;
import com.example.fitlink.nutrition.dto.GroceryDtos.ShoppingItem;
import com.example.fitlink.nutrition.model.DietPlanBucket;
import com.example.fitlink.nutrition.model.DietPlanSource;
import com.example.fitlink.nutrition.model.GroceryCategory;
import com.example.fitlink.nutrition.model.GroceryItem;
import com.example.fitlink.nutrition.model.GroceryList;
import com.example.fitlink.nutrition.model.GroceryListRequest;
import com.example.fitlink.nutrition.model.GroceryTemplate;
import com.example.fitlink.nutrition.model.GroceryTemplateItem;
import com.example.fitlink.nutrition.model.PortionUnit;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;

/** Entity ↔ DTO translation for the grocery screens, plus the parsing of the
 *  two client-supplied enums, which is the only place a bad value can arrive. */
@Component
public class GroceryListMapper {

    public GroceryListResponse toResponse(GroceryList list) {
        return toResponse(list, LocalDate.now());
    }

    public GroceryListResponse toResponse(GroceryList list, LocalDate today) {
        DietPlanBucket bucket = list.bucketOn(today);
        return new GroceryListResponse(
                list.getId(),
                list.getClient().getId(),
                list.getClient().getUser().getFullName(),
                list.getCoach() != null ? list.getCoach().getId() : null,
                list.getCoach() != null ? list.getCoach().getUser().getFullName() : null,
                list.getListDate(),
                list.getSource().name(),
                bucket.name(),
                list.getTitle(),
                list.getNotes(),
                list.getCompletedAt(),
                list.getItems().stream().map(this::toItem).toList(),
                (int) list.purchasedCount(),
                list.getItems().size(),
                clientCanEdit(list, bucket),
                clientCanTick(bucket),
                list.getCreatedAt(),
                list.getUpdatedAt());
    }

    /**
     * Whether the client may rewrite the list itself.
     *
     * <p>Two separate reasons it can be false, both borrowed wholesale from the
     * diet plan: a coach's list is not the client's to rewrite, and a day that
     * has gone by without being shopped is a record rather than a draft.
     */
    private boolean clientCanEdit(GroceryList list, DietPlanBucket bucket) {
        return list.getSource() == DietPlanSource.CLIENT && bucket != DietPlanBucket.UNUSED;
    }

    /**
     * Whether items may still be ticked off — and this is where the grocery
     * list stops being a copy of the diet plan.
     *
     * <p>A client may tick items on a list their coach wrote, because that is
     * the whole use of the thing: the coach says what to buy, only the person
     * in the shop knows what actually went in the trolley. What they may not do
     * is change what was asked for. An UNUSED day is closed to both, same as a
     * plan.
     */
    private boolean clientCanTick(DietPlanBucket bucket) {
        return bucket != DietPlanBucket.UNUSED;
    }

    public ShoppingItem toItem(GroceryItem i) {
        return new ShoppingItem(
                i.getId(),
                i.getCategory().name(),
                i.getName(),
                i.getBrand(),
                i.getQuantity(),
                i.getUnit() != null ? i.getUnit().name() : null,
                i.getNotes(),
                i.isPurchased(),
                i.getOrderIndex());
    }

    public ShoppingItem toItem(GroceryTemplateItem i) {
        return new ShoppingItem(
                i.getId(),
                i.getCategory().name(),
                i.getName(),
                i.getBrand(),
                i.getQuantity(),
                i.getUnit() != null ? i.getUnit().name() : null,
                i.getNotes(),
                false,
                i.getOrderIndex());
    }

    /**
     * Rebuilds a list's items from a submitted one, replacing whatever was
     * there — the same "replace on resubmit" the diet plan uses, because the
     * whole list is edited in one form.
     *
     * <p>Ticks survive the replace by name rather than by id: the submitted
     * rows are new objects with no ids, and a client who edits a quantity
     * halfway round the shop should not find their trolley emptied. A row whose
     * name is gone from the new list is gone with it.
     */
    public void replaceItems(GroceryList list, List<ShoppingItem> submitted) {
        List<String> alreadyBought = list.getItems().stream()
                .filter(GroceryItem::isPurchased)
                .map(i -> tickKey(i.getName(), i.getBrand()))
                .toList();

        list.getItems().clear();
        for (ShoppingItem item : clean(submitted, "list")) {
            list.getItems().add(GroceryItem.builder()
                    .groceryList(list)
                    .category(parseCategory(item.category()))
                    .name(item.name())
                    .brand(item.brand())
                    .quantity(item.quantity())
                    .unit(parseUnit(item.unit()))
                    .notes(item.notes())
                    .purchased(Boolean.TRUE.equals(item.purchased())
                            || alreadyBought.contains(tickKey(item.name(), item.brand())))
                    .orderIndex(item.orderIndex())
                    .build());
        }
    }

    /** The template counterpart. Same rows minus the tick, which a template has
     *  no business carrying — see phase_ad_grocery_lists.sql. */
    public void replaceItems(GroceryTemplate template, List<ShoppingItem> submitted) {
        template.getItems().clear();
        for (ShoppingItem item : clean(submitted, "template")) {
            template.getItems().add(GroceryTemplateItem.builder()
                    .template(template)
                    .category(parseCategory(item.category()))
                    .name(item.name())
                    .brand(item.brand())
                    .quantity(item.quantity())
                    .unit(parseUnit(item.unit()))
                    .notes(item.notes())
                    .orderIndex(item.orderIndex())
                    .build());
        }
    }

    /**
     * The rows of an existing list as a fresh submission: ids dropped, ticks
     * stripped. A list copied onto a new day is a shop that hasn't happened
     * yet, however much of the original ended up in the cupboard.
     */
    public List<ShoppingItem> toFreshItems(GroceryList source) {
        return source.getItems().stream()
                .map(i -> new ShoppingItem(null, i.getCategory().name(), i.getName(), i.getBrand(),
                        i.getQuantity(), i.getUnit() != null ? i.getUnit().name() : null,
                        i.getNotes(), false, i.getOrderIndex()))
                .toList();
    }

    /** Two tins of the same brand are the same purchase; the same food from a
     *  different brand isn't, so the brand is part of what identifies a tick. */
    private String tickKey(String name, String brand) {
        return (name == null ? "" : name.trim().toLowerCase())
                + "|" + (brand == null ? "" : brand.trim().toLowerCase());
    }

    /**
     * Drops blank rows, trims the free text and resequences orderIndex, so the
     * stored order is the submitted order however the caller numbered it.
     *
     * @param owner what an empty list is empty of, for the error message
     */
    private List<ShoppingItem> clean(List<ShoppingItem> submitted, String owner) {
        List<ShoppingItem> kept = submitted == null ? List.of() : submitted.stream()
                .filter(i -> i.name() != null && !i.name().isBlank())
                .toList();
        if (kept.isEmpty()) {
            throw new BadRequestException("Add at least one item to this " + owner + ".");
        }
        return IntStream.range(0, kept.size())
                .mapToObj(i -> {
                    ShoppingItem raw = kept.get(i);
                    return new ShoppingItem(raw.id(), raw.category(), raw.name().trim(),
                            blankToNull(raw.brand()), raw.quantity(), raw.unit(),
                            blankToNull(raw.notes()), raw.purchased(), i);
                })
                .toList();
    }

    public GroceryTemplateResponse toResponse(GroceryTemplate t) {
        return new GroceryTemplateResponse(
                t.getId(),
                t.getName(),
                t.getNotes(),
                t.getItems().stream().map(this::toItem).toList(),
                t.getCreatedAt());
    }

    public GroceryListRequestResponse toResponse(GroceryListRequest r) {
        return new GroceryListRequestResponse(
                r.getId(),
                r.getClient().getId(),
                r.getClient().getUser().getFullName(),
                r.getCoach().getId(),
                r.getCoach().getUser().getFullName(),
                r.getClientPackage().getId(),
                r.getClientPackage().getCoachPackage().getName(),
                r.getListDate(),
                r.getStatus().name(),
                r.getNote(),
                r.getDeclineReason(),
                r.getCreatedAt(),
                r.getRespondedAt());
    }

    /** Defaults rather than rejects, the same call {@code DietPlanMapper} makes
     *  for an unlabelled meal: an uncategorised item is OTHER, which is closer
     *  to right than refusing the whole list over one dropdown. */
    private GroceryCategory parseCategory(String raw) {
        if (raw == null || raw.isBlank()) return GroceryCategory.OTHER;
        try {
            return GroceryCategory.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Unknown category: " + raw);
        }
    }

    private PortionUnit parseUnit(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return PortionUnit.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Unknown unit: " + raw);
        }
    }

    private String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }
}

/*
 * Super Resolution
 * Copyright (c) 2025-2026. 187J3X1-114514
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package io.homo.superresolution.common.gui.options;

import io.homo.superresolution.common.config.SuperResolutionConfig;
import io.homo.superresolution.common.gui.impl.Text;
import io.homo.superresolution.core.gui.core.backends.render.RenderContext;
import io.homo.superresolution.core.gui.widgets.switchs.LiquidGlassMaterialSwitch;
import io.homo.superresolution.core.gui.widgets.switchs.MaterialSwitch;

import java.util.function.Supplier;

public class BooleanSwitchOptionEntry extends AbstractOptionEntry<Boolean, BooleanSwitchOptionEntry> {
    protected MaterialSwitch aSwitch;
    private Supplier<Boolean> valueSupplier;

    public BooleanSwitchOptionEntry(Text name, Boolean value) {
        super(name, value);
    }

    @Override
    protected void init() {
        this.container = new OptionContainerWidget(this);
        initLayout();
        initWidget();
    }

    @Override
    protected void initLayout() {
    }

    @Override
    protected void initWidget() {
        aSwitch = (SuperResolutionConfig.isLiquidGlassEnabled()
                ? LiquidGlassMaterialSwitch.create() : MaterialSwitch.create())
                .setChecked(value);
        aSwitch.onChange(event -> {
            this.value = (Boolean) event.getNewValue();
            if (saveConsumer != null) {
                if (!saveConsumer.apply(this.value)) {
                    this.value = (Boolean) event.getOldValue();
                    aSwitch.setChecked(this.value);
                }
            }
            if (saveRunnable != null) {
                saveRunnable.run();
            }
        });
        aSwitch.setTooltipSupplier(this::resolveTooltip);
        container.addControl(aSwitch);
    }

    public void setCurrentValue(boolean value) {
        this.value = value;
        aSwitch.setChecked(value);
    }

    /** Refreshes dependent display state without saving or firing a user-change event. */
    public BooleanSwitchOptionEntry setValueSupplier(Supplier<Boolean> supplier) {
        valueSupplier = supplier;
        return this;
    }

    void refreshValueFromSupplier() {
        if (valueSupplier != null) {
            Boolean supplied = valueSupplier.get();
            if (supplied != null && !supplied.equals(value)) {
                setCurrentValue(supplied);
            }
        }
    }

    @Override
    public Boolean value() {
        return aSwitch.isChecked();
    }

    @Override
    public void tick(RenderContext ctx) {
        refreshValueFromSupplier();
        boolean enabled = updateRequirements();
        aSwitch.setDisabled(!enabled);
    }
}

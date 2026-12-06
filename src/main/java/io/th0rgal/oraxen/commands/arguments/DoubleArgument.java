package io.th0rgal.oraxen.commands.arguments;

import org.bukkit.command.CommandSender;

import java.util.List;

public class DoubleArgument extends OraxenArgument<Double> {

    public DoubleArgument(String name) {
        super(name);
    }

    @Override
    protected ParseResult<Double> parseValue(CommandSender sender, List<String> input, int index) {
        try {
            double value = Double.parseDouble(input.get(index));
            if (!Double.isFinite(value)) return ParseResult.failure();
            return ParseResult.success(value, 1);
        } catch (NumberFormatException e) {
            return ParseResult.failure();
        }
    }
}

package io.th0rgal.oraxen.commands;

import io.th0rgal.oraxen.utils.logs.Logs;
import io.th0rgal.oraxen.utils.schema.SchemaGenerator;

public class SchemaCommand {

    public OraxenCommand getSchemaCommand() {
        return new OraxenCommand("schema")
                .withPermission("oraxen.command.schema")
                .executes((sender, args) -> {
                    Logs.logInfo("The Oraxen schema is being generated.");
                    if (SchemaGenerator.generateAndSave()) {
                        sender.sendPlainMessage("Schema generated; Check plugins/Oraxen/oraxen-schema.json.");
                    } else {
                        sender.sendPlainMessage("Failed to generate schema; Check console for details.");
                    }
                });
    }
}

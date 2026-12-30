# Backup and migration

[Housekeeper](../README.md) · [User guide](guide.en.md)

## Before an upgrade

Keep a private backup of the matching `deploy/.<environment>.env` file and persistent volumes for each deployment. Preserve `HK_CONFIG_KEY` for saved settings. Never commit these files. Use consistent database backups or stop services before taking volume snapshots. Verify recovery in an isolated environment before replacing the original data.

## Avatar files

Back up MySQL and its matching uploads directory together. Pause writes for a consistent snapshot. Restore both before restarting the stack. Preserve the avatars subdirectory and its permissions. Inventory and floor plan exports exclude personal profiles.

Before upgrading take a database backup. Startup converts old JPEG data URLs in transactions of up to 32 rows. Completed rows are skipped on restart. Fix invalid legacy records or directory permissions before retrying a failed migration. Older binaries require the pre-upgrade database backup. File deletion after commit is best effort. A crash or failed removal can leave an unreferenced file.

## Moving to a fresh account

1. Use **Floor plan → Import / export** to export one or all plans. Import these first at the destination to establish rooms and furniture. Use individual plans if the combined file exceeds 5 MiB.
2. Transfer inventory as described below. Check one item inside a named piece of furniture and verify its quantity and expiry date.
3. Transfer [prompt presets](ai-configuration.md#move-prompts-between-environments) separately. Configure provider credentials on the destination.

These JSON files exclude conversations, memories, reminders and credentials. Use a full backup to preserve those records. Plan import skips identical plans. Reimporting a uniquely named, otherwise identical plan can restore missing room links. A different layout is saved separately.

## Move inventory between environments

In Overview, Inventory or Rooms, choose **Import / export → All rooms and items → Export JSON**. In the new environment sign into the intended account, open the same dialog, choose the JSON file, check the counts, and click **Import now**. The other export scopes are rooms only, or all items plus referenced rooms. Search filters are ignored. Files are UTF-8 JSON, with a 5 MiB import limit.

The version 1 format uses `format: "housekeeper.inventory"`, numeric `version: 1`, and arrays `rooms` and `items`. Rooms are linked by name. Items keep names, descriptions, image URLs, quantities, ISO expiry dates and locations. No account IDs, credentials or database IDs are transferred. Floor plans and image binaries are excluded. An item is linked to furniture only when its plan name, furniture name and room constraints identify one destination match. Otherwise it keeps its room and the report counts the missing link.

Import is an additive transaction, not a sync. Existing rooms with identical names are reused without overwriting their metadata. Identical item records are matched by all stored fields and resolved location, respecting multiple copies within the file. Changed quantities or expiry dates create separate records. Replaying a file against unchanged inventory adds nothing. Invalid files make no changes. Import only files you trust since item images can reference external hosts.

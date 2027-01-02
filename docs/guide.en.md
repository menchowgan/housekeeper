# Housekeeper user guide

[Back to README](../README.md) · [简体中文](guide.zh-CN.md) · [Français](guide.fr.md)

New here? Follow the milk example below. If you already have a backup, skip to [Moving your data](#moving-your-data) before adding anything by hand.

## Roles

New users have access to the overview, items, expiry filters, rooms, floor plans and JSON transfers. Members can also use AI chat and settings, custom reminders and all personal plugins. Administrators can additionally manage users and monitor the system. Change roles in User management. Changes apply to subsequent requests and preserve account data.

## Profile

Open Settings → Profile or select your picture in the header. Pick a JPG, PNG or WebP up to 5 MB and preview the centered crop. Set a nickname or leave it blank to display your username. Select suggested interests or press Enter to add your own, up to 12. Save the profile to sync it across devices. Your login remains unchanged. Interests are not automatically sent to AI.

## Getting started

Open the address supplied by your administrator. Sign in or choose **Register**. Usernames are unique and case-insensitive. A new password must be 8 to 128 characters and include an uppercase letter, a lowercase letter, a number and a special character. Each account has its own inventory, floor plans and AI settings. Use the top bar to change the language or theme. **Overview** shows stock totals, recent additions and expiry alerts. You can manage inventory without configuring AI.

### Put two cartons of milk in the fridge

1. Go to **Rooms → Add room**. Enter “Kitchen” and save.
2. Go to **Floor plan → New plan**. Name it “Home”, choose **Edit layout** and draw a room. Select the shape and set **Link room** to “Kitchen”.
3. Place a piece of furniture inside the kitchen, name it “Fridge” and select **Save layout**. For a room-only inventory, skip steps 2 and 3.
4. Open **Inventory → Add item**. Enter “Milk”, set the quantity to 2, choose Kitchen and Fridge, and enter the expiry date printed on the carton. Save the item. Furniture is optional.
5. Search for “Milk” in **Inventory**. On the floor plan, leave edit mode and click the kitchen to see everything in the room. Click the fridge to see only its contents.

A room in the inventory and a shape on the plan are separate. If clicking a shape does nothing, check **Link room** and save the layout. A label alone does not create the link.

## Finding and updating items

- Search **Inventory** by item or furniture name. Combine the room and expiry filters to narrow the results. Select a record to change its quantity, location or date. Keep cartons with different expiry dates in separate records.
- Quantities are positive whole numbers. Change 2 to 1 after using one carton. Delete the record after using the last carton.
- In **Inventory** or **Rooms**, choose **Bulk delete**. Check the records and the count before confirming. **Select all listed** applies to the current list. Deleting an item removes all units in that record.
- Deleting a room keeps its items under **Unassigned** and unlinks the room on the plan. If you recreate the room with the same name, link it again.

## Expiry alerts and personal reminders

**Expiry alerts** lists overdue items and those expiring today or in the next seven days. Items without an expiry date do not appear automatically.

For a separate task, set up the assistant below and say “Remind me to buy milk tomorrow at 8 pm.” Check the text and time on the card, then choose **Confirm reminder**. Look for the entry under **Expiry alerts → Custom reminders**. When done, select **Complete and remove**.

> A chat reply saying “I’ll remember” does not guarantee that a reminder exists. Check the list. Untimed entries are to-do items. While the site is open, it checks scheduled reminders about every 15 seconds using Beijing time (UTC+8). Closing the site stops these alerts. There is no phone push notification. Pending entries remain available when you sign back in.

## AI assistant

1. Open **Settings → Model settings**. Choose a provider and main chat model, enter the API key if needed, and select **Save settings**. Keep keys out of prompts and chat messages.
2. In **Settings → AI assistant**, enable **Allow inventory access** to use stock tools and reminder proposals. Relevant items, locations and dates may be sent to your model provider.
3. Open **AI assistant → New chat**. Ask “How many cartons of milk are in the fridge?” Then try a change.

| Goal | What to say | What to check |
| --- | --- | --- |
| Add several items | “Add six eggs to the kitchen and two boxes of tissues to the living room.” | Edit each name, quantity and room, then choose **Add all to inventory**. |
| Use one unit | “Subtract one carton of milk from the fridge.” | Check the batch and the change from 2 to 1. |
| Change an expiry date | “Change the expiry date of the milk in the fridge to next Friday.” | Check the exact calendar date on the card. |

If the proposal is wrong, cancel it and explain the correction. Sending another regular question cancels a pending action. If the quantity would reach zero, use **Confirm deletion** on the card. If stock has changed since the preview, check the latest quantity and ask again.

### Voice controls

Use a browser with speech recognition over HTTPS or localhost. Allow microphone access. The browser may process speech and replies online.

- **Hold to talk** fills the message box when you release the button. Review the text before sending.
- Under **Settings → Plugins**, enable **Read aloud** to preview a voice, adjust speed or stop playback. Voice plugin preferences are stored for this account in this browser.
- Enable **Continuous voice chat** and choose **Start conversation** in the chat. The assistant sends each utterance automatically, pauses listening during playback and listens again afterwards. **Read aloud** is optional. Say “end conversation” or click **End conversation** to leave.
- Say “confirm” or “cancel” for quantity changes, date changes and reminders. Continuous mode sends these commands automatically. Use the card for additions, moves and deletions.

### Personalizing the assistant

- **AI model assignments** lets you choose models by task. In **Recall & budget**, test retrieval and adjust the number of results, similarity threshold and context allocation.
- In **Settings → AI assistant**, enable **Recall history** or **Conversation summary** as needed. Use **Manage memory** to inspect, edit or remove memories. When deleting a chat, check whether you also want to delete its memories.
- In **Prompts**, edit presets and groups, then choose **Save all changes**. The chat can follow the default preset or use a preset for that session.

## Plugin center

Filter **Settings → Plugins** by Browser or Server. Browser preferences are local. Server settings follow the account.

Enable **Household activity** and select the categories to track. Add an item, return to the center and choose **Refresh → Run history**. Adding three records in one batch produces one run with a count of three. The last 100 runs are kept. Clearing history preserves totals. Disabled periods are not backfilled.

## Moving your data

Export separate JSON files from the source account. Back up the destination first, sign in to the intended account and import in this order.

| Order | Where | What to do |
| --- | --- | --- |
| 1 | Floor plan → Import / export | Export the current plan or all plans. Import plans first to establish rooms and furniture. |
| 2 | Inventory → Import / export | Export all rooms and items. Select the file at the destination, check the counts and choose **Import now**. |
| 3 | Settings → Prompts | Import presets or groups, review them and choose **Save all changes**. |

Plan and inventory imports accept UTF-8 JSON files up to 5 MiB each. Inventory exports ignore search filters and store item images as URLs. Imports reuse rooms by name and skip identical records. Different quantities or dates may create new records. If a furniture match is ambiguous, check the report and assign the furniture manually.

Reimporting the original plan can restore missing room links when the plan name is unique on both sides and the rest of the layout matches. Imported prompt presets become copies. Imported groups are appended to the current preset. These exports omit account credentials, chat history, reminders and API keys. Keep a separate full backup.

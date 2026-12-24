// SQL and field names are application constants. All values are bound separately.
export function database(connection) {
  const numeric = new Set(["seq", "seen", "sent", "created", "updated", "expires", "since", "unread"])
  return {
    async query({text,values}) {
      const result = await connection.unsafe(text,values)
      for (const row of result) {
        for (const name of numeric) if (typeof row[name] === "string") {
          const value = Number(row[name])
          if (!Number.isSafeInteger(value)) throw new RangeError("Invalid integer")
          row[name] = value
        }
      }
      return {rows:result, count:result.count}
    },
    async batch(statements) {
      return connection.begin(async tx => {
        for (const {text,values} of statements) await tx.unsafe(text,values)
      })
    }
  }
}

type Props = {
  rows: { label: string; value: string }[];
};

export function DetailList({ rows }: Props) {
  return (
    <dl className="details">
      {rows.map(({ label, value }) => (
        <div key={label}>
          <dt>{label}</dt>
          <dd>{value}</dd>
        </div>
      ))}
    </dl>
  );
}
